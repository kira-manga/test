package com.ukkera.pos.security

import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.core.PeerId
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSRecursiveLock
import platform.Foundation.NSUserDomainMask
import kotlin.coroutines.cancellation.CancellationException

/** Observed official P2pKit `RpcPlatform.ios()` transport identity facts captured during SDK acquisition. */
public data class IosFreshDevicePairingSdkFacts(
    public val appId: AppId,
    public val peerId: PeerId,
    public val fingerprint: PeerFingerprint,
    public val pairingQr: String,
    public val exactDeviceName: String,
) {
    override fun toString(): String = "IosFreshDevicePairingSdkFacts([REDACTED])"
}

/**
 * Independent iOS private-namespace + Keychain storage-key custody for paired Client credential
 * and per-actor intent journals. Owned by the active LAN Client attachment so transferring and
 * closing [IosFreshDevicePairingTarget] during RPC handoff never closes active Client journals.
 */
@OptIn(ExperimentalForeignApi::class)
public class IosPairedClientJournalCustody internal constructor(
    public val storageKey: IosSelfOwnedStorageKey,
    public val isSimulatorFixture: Boolean,
    private val lease: IosPrivateNamespaceLease,
    private val onConfirmedClose: () -> Unit,
) {
    private val lock = NSRecursiveLock()
    private var closed = false

    public fun assertContinuity(): Unit = lock.withFreshTargetLock {
        check(!closed) { "iOS paired Client journal custody is closed" }
        lease.assertContinuity()
    }

    public fun readJournalFile(journalScope: String, name: String, maximumBytes: Int): ByteArray? = lock.withFreshTargetLock {
        check(!closed) { "iOS paired Client journal custody is closed" }
        lease.readJournalFile(journalScope, name, maximumBytes)
    }

    public fun replaceJournalFileAtomic(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int): Unit =
        lock.withFreshTargetLock {
            check(!closed) { "iOS paired Client journal custody is closed" }
            lease.replaceJournalFileAtomic(journalScope, name, bytes, maximumBytes)
        }

    public fun createExclusiveJournalFile(journalScope: String, name: String, bytes: ByteArray, maximumBytes: Int): Unit =
        lock.withFreshTargetLock {
            check(!closed) { "iOS paired Client journal custody is closed" }
            lease.createExclusiveJournalFile(journalScope, name, bytes, maximumBytes)
        }

    public fun listJournalFileNames(journalScope: String, prefix: String = ""): List<String> = lock.withFreshTargetLock {
        check(!closed) { "iOS paired Client journal custody is closed" }
        lease.listJournalFileNames(journalScope, prefix)
    }

    public fun deleteJournalFileIfPresent(journalScope: String, name: String): Unit = lock.withFreshTargetLock {
        check(!closed) { "iOS paired Client journal custody is closed" }
        lease.deleteJournalFileIfPresent(journalScope, name)
    }

    public fun readLegacyRootJournalFile(name: String, maximumBytes: Int): ByteArray? = lock.withFreshTargetLock {
        check(!closed) { "iOS paired Client journal custody is closed" }
        lease.readLegacyRootJournalFile(name, maximumBytes)
    }

    public fun replaceLegacyRootJournalFileAtomic(name: String, bytes: ByteArray, maximumBytes: Int): Unit =
        lock.withFreshTargetLock {
            check(!closed) { "iOS paired Client journal custody is closed" }
            lease.replaceLegacyRootJournalFileAtomic(name, bytes, maximumBytes)
        }

    public fun createExclusiveLegacyRootJournalFile(name: String, bytes: ByteArray, maximumBytes: Int): Unit =
        lock.withFreshTargetLock {
            check(!closed) { "iOS paired Client journal custody is closed" }
            lease.createExclusiveLegacyRootJournalFile(name, bytes, maximumBytes)
        }

    public fun listLegacyRootJournalFileNames(prefix: String = ""): List<String> = lock.withFreshTargetLock {
        check(!closed) { "iOS paired Client journal custody is closed" }
        lease.listLegacyRootJournalFileNames(prefix)
    }

    public fun deleteLegacyRootJournalFileIfPresent(name: String): Unit = lock.withFreshTargetLock {
        check(!closed) { "iOS paired Client journal custody is closed" }
        lease.deleteLegacyRootJournalFileIfPresent(name)
    }

    public fun close(): Unit = lock.withFreshTargetLock {
        if (closed) return@withFreshTargetLock
        var firstError: Throwable? = null
        fun step(block: () -> Unit) {
            try {
                block()
            } catch (t: Throwable) {
                if (firstError == null) firstError = t else if (firstError !== t) firstError!!.addSuppressed(t)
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

    override fun toString(): String = "IosPairedClientJournalCustody([REDACTED])"
}

@Serializable
private data class IosFreshResponseSlotStateV1(
    val index: Int,
    val responseId: String,
    val readmission: Boolean = false,
    val actionId: String? = null,
    val challengeDigest: String? = null,
    val possessionDigest: String? = null,
    val approvedMasterImported: Boolean = false,
    val retiredByDigest: String? = null,
)

@Serializable
private data class IosFreshDevicePairingPersistedStateV1(
    val version: Int = 1,
    val preparationId: String,
    val deviceId: String,
    val keyId: String,
    val organizationId: String,
    val companyId: String,
    val branchId: String,
    val capabilities: List<String>,
    val protection: String,
    val publicPointHex: String,
    val descriptorHex: String,
    val sdkAcquisitionId: String? = null,
    val exactDeviceName: String? = null,
    val sdkIdentityHex: String? = null,
    val credentialJournalEnrolledActionId: String? = null,
    val slots: List<IosFreshResponseSlotStateV1>,
)

private val iosFreshTargetJson = Json { ignoreUnknownKeys = false; encodeDefaults = true }

private inline fun <T> NSRecursiveLock.withFreshTargetLock(block: () -> T): T {
    lock()
    return try {
        block()
    } finally {
        unlock()
    }
}

/**
 * Genuine iPhone/iPad fresh-device pairing target custody implementing [LocalOriginalPairingTarget].
 *
 * Uses a dedicated private namespace (`fresh-device-target-v1`) completely isolated from Master
 * installation custody, a Keychain P-256 [IosSelfOwnedSigningKey] (pinned to `SECURE_HARDWARE` on
 * physical production devices and `OS_ISOLATED` on simulator fixtures), a Keychain AES-256-GCM
 * [IosSelfOwnedStorageKey], write-once pairing artifact persistence under a validated `pairing-`
 * journal scope, shared [NativeDevicePairingApprovedMasterPolicyV1] coherence checking, dual
 * canonical low-S P-256 ECDSA-SHA256 verification ([IosSelfOwnedSigningKey.verifyP256LowSP1363])
 * for founding root announcements, head-endorsed approvals, and unsigned terminal retirements, and
 * one-shot independent [IosPairedClientJournalCustody] (`paired-client-journals-v1`).
 */
@OptIn(ExperimentalForeignApi::class)
public class IosFreshDevicePairingTarget private constructor(
    public val composition: SelfOwnedIosCompositionNamespaceV1,
    public val targetBinding: SelfOwnedIosInstalledTargetBindingV1,
    private val containerBase: String,
    private val appIdGroup: String?,
    public val isSimulatorFixture: Boolean,
    private val lease: IosPrivateNamespaceLease,
    private val storageKey: IosSelfOwnedStorageKey,
    private val signingKey: IosSelfOwnedSigningKey,
    private var state: IosFreshDevicePairingPersistedStateV1,
    private val stateAad: ByteArray,
    private val onConfirmedClose: () -> Unit,
) : LocalOriginalPairingTarget {
    private val lock = NSRecursiveLock()
    @kotlin.concurrent.Volatile
    private var denied = false
    private var closed = false
    private val artifactScope: String = computeArtifactScope(DomainId(state.preparationId))

    override val compositionProfile: LocalCompositionSdkProfileV1 = when (composition.mode) {
        LocalSetupCompositionMode.LIVE -> LocalMasterSdkProfileV1
        LocalSetupCompositionMode.TRAINING -> LocalTrainingSdkProfileV1(requireNotNull(composition.trainingSlot))
    }

    private fun requireActiveLocked() {
        check(!closed && !denied) { "iOS fresh-device pairing target is unavailable" }
        lease.assertContinuity()
    }

    private fun scopeLocked(): BranchScope = BranchScope(
        organizationId = DomainId(state.organizationId),
        companyId = DomainId(state.companyId),
        branchId = DomainId(state.branchId),
    )

    private fun descriptorLocked(): LocalDevicePairingTargetDescriptor {
        val bytes = IosP256LowS.hexToBytes(state.descriptorHex)
        return try {
            LocalDevicePairingTargetDescriptor.decode(bytes)
        } finally {
            bytes.fill(0)
        }
    }

    private fun sdkIdentityLocked(): LocalDevicePairingSdkIdentityV2? {
        val hex = state.sdkIdentityHex ?: return null
        val bytes = IosP256LowS.hexToBytes(hex)
        return try {
            LocalDevicePairingSdkIdentityV2.decode(bytes)
        } finally {
            bytes.fill(0)
        }
    }

    private fun reservedIdsLocked(): Set<DomainId> = buildSet {
        add(DomainId(state.preparationId))
        add(DomainId(state.deviceId))
        add(DomainId(state.keyId))
        add(DomainId(state.organizationId))
        add(DomainId(state.companyId))
        add(DomainId(state.branchId))
        state.sdkAcquisitionId?.let { add(DomainId(it)) }
        state.credentialJournalEnrolledActionId?.let { add(DomainId(it)) }
        for (slot in state.slots) {
            add(DomainId(slot.responseId))
            slot.actionId?.let { add(DomainId(it)) }
        }
    }

    private fun nextDistinctIdLocked(extraForbidden: Set<DomainId> = emptySet()): DomainId {
        val forbidden = reservedIdsLocked() + extraForbidden
        var candidate = DomainId.random()
        while (candidate in forbidden) {
            candidate = DomainId.random()
        }
        return candidate
    }

    private fun referenceForSlotLocked(slot: IosFreshResponseSlotStateV1): LocalDevicePairingTargetReference {
        val sdk = sdkIdentityLocked()
        val phase = when {
            slot.possessionDigest != null -> LocalDevicePairingTargetPhase.RESPONSE_COMPLETED
            slot.challengeDigest != null -> LocalDevicePairingTargetPhase.RESPONSE_SIGNING_INTENT
            slot.index > 0 -> LocalDevicePairingTargetPhase.RESPONSE_ALLOCATION_READY
            sdk != null -> LocalDevicePairingTargetPhase.SDK_READY
            else -> LocalDevicePairingTargetPhase.KEY_READY
        }
        return LocalDevicePairingTargetReference(
            originalPreparationId = DomainId(state.preparationId),
            deviceId = DomainId(state.deviceId),
            keyId = DomainId(state.keyId),
            phase = phase,
            originalResponseId = DomainId(slot.responseId),
            originalPairingActionId = slot.actionId?.let(::DomainId),
            challengeDigest = slot.challengeDigest?.let(::PayloadDigest),
            originalSdkAcquisitionId = state.sdkAcquisitionId?.let(::DomainId),
            sdkIdentityDigest = sdk?.descriptorDigest,
        )
    }

    private fun persistStateLocked(next: IosFreshDevicePairingPersistedStateV1) {
        val encoded = iosFreshTargetJson.encodeToString(next).encodeToByteArray()
        try {
            require(encoded.size <= MAXIMUM_STATE_PLAINTEXT_BYTES) {
                "iOS fresh-device target state exceeds bounded plaintext size"
            }
            val sealed = storageKey.seal(encoded, stateAad)
            lease.replaceFileAtomic(STATE_FILE, sealed, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
        } finally {
            encoded.fill(0)
        }
        state = next
    }

    private fun artifactAad(name: String): ByteArray =
        "$ARTIFACT_AAD_PREFIX${composition.directoryLabel}|${state.preparationId}|$name".encodeToByteArray()

    private fun writeArtifactExclusiveLocked(name: String, plaintext: ByteArray, maxPlaintextBytes: Int) {
        val aad = artifactAad(name)
        val sealed = storageKey.sealJournal(plaintext, aad, maxPlaintextBytes)
        val maxFileBytes = maxPlaintextBytes + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES
        lease.createExclusiveJournalFile(artifactScope, name, sealed, maxFileBytes)
    }

    private fun readArtifactLocked(name: String, maxPlaintextBytes: Int): ByteArray? {
        val maxFileBytes = maxPlaintextBytes + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES
        val sealed = lease.readJournalFile(artifactScope, name, maxFileBytes) ?: return null
        return storageKey.openJournal(sealed, artifactAad(name), maxPlaintextBytes)
    }

    public fun original(): LocalDevicePairingTargetReference = lock.withFreshTargetLock {
        requireActiveLocked()
        referenceForSlotLocked(state.slots.last())
    }

    public fun recoverApprovedReference(originalPairingActionId: DomainId): LocalDevicePairingTargetReference =
        lock.withFreshTargetLock {
            requireActiveLocked()
            val slot = state.slots.singleOrNull {
                it.actionId == originalPairingActionId.value && it.approvedMasterImported
            } ?: selfOwnedFail(SelfOwnedInstallationFailureV1.UNAVAILABLE)
            referenceForSlotLocked(slot)
        }

    public fun descriptor(): LocalDevicePairingTargetDescriptor = lock.withFreshTargetLock {
        requireActiveLocked()
        descriptorLocked()
    }

    public suspend fun acquireSdkIdentity(
        appId: AppId,
        deviceName: String,
        captureTransportIdentity: suspend (AppId, String) -> IosFreshDevicePairingSdkFacts,
    ): LocalDevicePairingSdkIdentityV2 {
        LocalDevicePairingProfileV2.validateAcquisitionText(appId.value)
        LocalDevicePairingProfileV2.validateAcquisitionText(deviceName)
        val (expectedScope, existingSdk, prepId, desc) = lock.withFreshTargetLock {
            requireActiveLocked()
            val existing = sdkIdentityLocked()
            if (existing != null) {
                require(existing.appId == appId && state.exactDeviceName == deviceName) {
                    "Existing iOS SDK identity parameters differ"
                }
            }
            Quad(scopeLocked(), existing, DomainId(state.preparationId), descriptorLocked())
        }
        if (existingSdk != null) return existingSdk
        require(appId == compositionProfile.appId(expectedScope)) {
            "Requested SDK AppId does not match iOS composition profile"
        }
        val facts = captureTransportIdentity(appId, deviceName)
        require(facts.appId == appId && facts.exactDeviceName == deviceName) {
            "Captured iOS SDK transport identity does not match requested AppId/deviceName"
        }
        return lock.withFreshTargetLock {
            requireActiveLocked()
            sdkIdentityLocked()?.let { already ->
                require(
                    already.matchesSdkTransportIdentity(facts.appId, facts.peerId, facts.fingerprint, facts.pairingQr) &&
                        state.exactDeviceName == facts.exactDeviceName,
                ) { "Conflicting iOS SDK identity already retained" }
                return@withFreshTargetLock already
            }
            val acquisitionId = nextDistinctIdLocked()
            val captured = LocalDevicePairingSdkIdentityV2.captureIos(
                originalAcquisitionId = acquisitionId,
                originalPreparationId = prepId,
                target = desc,
                installedApplication = targetBinding.target,
                appId = facts.appId,
                peerId = facts.peerId,
                fingerprint = facts.fingerprint,
                pairingQr = facts.pairingQr,
            )
            val wire = captured.copyWireBytes()
            try {
                persistStateLocked(
                    state.copy(
                        sdkAcquisitionId = acquisitionId.value,
                        exactDeviceName = facts.exactDeviceName,
                        sdkIdentityHex = IosP256LowS.bytesToHex(wire),
                    ),
                )
            } finally {
                wire.fill(0)
            }
            captured
        }
    }

    public fun recoverSdkIdentity(): LocalDevicePairingSdkIdentityV2 = lock.withFreshTargetLock {
        requireActiveLocked()
        sdkIdentityLocked() ?: selfOwnedFail(SelfOwnedInstallationFailureV1.UNAVAILABLE)
    }

    public fun respond(challenge: LocalDevicePairingChallenge): LocalDevicePairingPossession =
        respondInternal(challenge, readmission = false)

    public fun respondReadmission(challenge: LocalDevicePairingChallenge): LocalDevicePairingPossession =
        respondInternal(challenge, readmission = true)

    private fun requireChallengeMatchesOwnTargetLocked(
        challenge: LocalDevicePairingChallenge,
        requireSdkMatch: Boolean,
    ) {
        val desc = descriptorLocked()
        val requested = challenge.requested
        val challengeTarget = requested.target.copyWireBytes()
        val ownTarget = desc.copyWireBytes()
        try {
            if (!challengeTarget.contentEquals(ownTarget)) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
            }
        } finally {
            challengeTarget.fill(0)
            ownTarget.fill(0)
        }
        if (requested.request.scope != scopeLocked() ||
            requested.target.admission.deviceId != DomainId(state.deviceId) ||
            requested.target.keyId != DomainId(state.keyId)
        ) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        }
        val sdk = sdkIdentityLocked()
        if (requireSdkMatch) {
            val actualSdk = sdk ?: selfOwnedFail(SelfOwnedInstallationFailureV1.UNAVAILABLE)
            val challengeSdk = requested.sdkIdentity ?: selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
            val challengeSdkBytes = challengeSdk.copyWireBytes()
            val ownSdkBytes = actualSdk.copyWireBytes()
            try {
                if (!challengeSdkBytes.contentEquals(ownSdkBytes)) {
                    selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
                }
            } finally {
                challengeSdkBytes.fill(0)
                ownSdkBytes.fill(0)
            }
            val master = requested.masterSdkOriginal
            if (master != null && master.compositionProfile != compositionProfile) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
            }
        } else if (sdk != null && requested.sdkIdentity != null) {
            val challengeSdkBytes = requested.sdkIdentity!!.copyWireBytes()
            val ownSdkBytes = sdk.copyWireBytes()
            try {
                if (!challengeSdkBytes.contentEquals(ownSdkBytes)) {
                    selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
                }
            } finally {
                challengeSdkBytes.fill(0)
                ownSdkBytes.fill(0)
            }
        }
    }

    private fun requireReadmissionAnchorLocked(
        challenge: LocalDevicePairingChallenge,
        previousSlotIndex: Int,
        allowRetirementDigest: Boolean = false,
    ) {
        val input = challenge.requested.readmission ?: selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        if (input.mode != LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL ||
            (!allowRetirementDigest && challenge.body.previousUnsignedRetirementDigest != null)
        ) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        }
        val previousSlot = state.slots.singleOrNull { it.index == previousSlotIndex && it.approvedMasterImported }
            ?: selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        val (approved, previousRecord) = readAndVerifyApprovedMasterWithRecordLocked(previousSlot.index)
        if (input.previousOriginal.originalActionId != approved.originalPairingActionId ||
            input.previousOriginal.originalRequestId != approved.originalRequestId ||
            input.previousOriginal.authorityDigest != approved.approvalCertificateDigest ||
            !LocalMasterSdkOriginal.same(input.masterSdkOriginal, approved.masterSdkOriginal)
        ) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        }
        val oldAdmission = LocalDeviceAdmissionPlaintextCodecV1.encode(previousRecord.body.requested().admission)
        val selectedAdmission = LocalDeviceAdmissionPlaintextCodecV1.encode(input.previousOriginal.admission)
        val ownSdk = approved.targetSdkIdentity.copyWireBytes()
        val suppliedSdk = input.sdkIdentity.copyWireBytes()
        try {
            if (!oldAdmission.contentEquals(selectedAdmission) || !ownSdk.contentEquals(suppliedSdk)) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
            }
        } finally {
            oldAdmission.fill(0)
            selectedAdmission.fill(0)
            ownSdk.fill(0)
            suppliedSdk.fill(0)
        }
        requireSameRetainedOrigin(previousRecord.body.origin, challenge.body.origin)
    }

    private fun respondInternal(
        challenge: LocalDevicePairingChallenge,
        readmission: Boolean,
    ): LocalDevicePairingPossession = lock.withFreshTargetLock {
        requireActiveLocked()
        requireChallengeMatchesOwnTargetLocked(challenge, requireSdkMatch = true)
        val isReadmissionChallenge = challenge.requested.readmission != null
        if (isReadmissionChallenge != readmission) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        }

        // Idempotent replay is restricted strictly to the CURRENT active slot with matching readmission mode.
        val activeSlot = state.slots.last()
        if (activeSlot.actionId == challenge.originalActionId.value) {
            if (activeSlot.readmission != readmission || activeSlot.challengeDigest != challenge.challengeDigest.value) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
            }
            if (activeSlot.possessionDigest != null) {
                val retainedChallenge = readChallengeLocked(activeSlot.index)
                val suppliedBytes = challenge.copyWireBytes()
                val retainedBytes = retainedChallenge.copyWireBytes()
                try {
                    if (!suppliedBytes.contentEquals(retainedBytes)) {
                        selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
                    }
                } finally {
                    suppliedBytes.fill(0)
                    retainedBytes.fill(0)
                }
                return@withFreshTargetLock readPossessionLocked(activeSlot.index)
            }
            // Interrupted after forced RESPONSE_SIGNING_INTENT before completion: refuse silent re-signing.
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }

        // Never reuse an actionId from any prior slot.
        if (state.slots.any { it.actionId == challenge.originalActionId.value }) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        }

        val currentSlot = if (readmission) {
            if (activeSlot.approvedMasterImported && activeSlot.retiredByDigest == null) {
                if (state.slots.size >= LocalDevicePairingProfileV1.MAXIMUM_ACTIONS) {
                    selfOwnedFail(SelfOwnedInstallationFailureV1.CAPACITY_EXHAUSTED)
                }
                requireReadmissionAnchorLocked(challenge, activeSlot.index, allowRetirementDigest = false)
                val nextResponseId = nextDistinctIdLocked(setOf(challenge.originalActionId, challenge.requested.request.requestId))
                IosFreshResponseSlotStateV1(
                    index = activeSlot.index + 1,
                    responseId = nextResponseId.value,
                    readmission = true,
                )
            } else if (activeSlot.actionId == null && activeSlot.possessionDigest == null &&
                activeSlot.retiredByDigest == null && !activeSlot.approvedMasterImported && activeSlot.index > 0
            ) {
                // Post-retirement readmission continuation: verify BOTH the unsigned retirement link
                // AND the previously approved original anchor named in the readmission definition.
                val priorSlot = state.slots[state.slots.size - 2]
                val priorRetirementDigest = priorSlot.retiredByDigest
                    ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                if (challenge.body.previousUnsignedRetirementDigest?.value != priorRetirementDigest) {
                    selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
                }
                val priorRetirement = readRetirementLocked(priorSlot.index)
                requireSameRetainedOrigin(priorRetirement.record.body.origin, challenge.body.origin)
                val input = challenge.requested.readmission ?: selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
                val approvedSlot = state.slots.singleOrNull {
                    it.actionId == input.previousOriginal.originalActionId.value && it.approvedMasterImported
                } ?: selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
                requireReadmissionAnchorLocked(challenge, approvedSlot.index, allowRetirementDigest = true)
                activeSlot.copy(readmission = true)
            } else {
                selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
            }
        } else {
            if (activeSlot.actionId != null || activeSlot.possessionDigest != null ||
                activeSlot.retiredByDigest != null || activeSlot.approvedMasterImported ||
                state.slots.any { it.approvedMasterImported }
            ) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
            }
            if (activeSlot.index == 0) {
                if (challenge.body.previousUnsignedRetirementDigest != null) {
                    selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
                }
            } else {
                val priorSlot = state.slots[state.slots.size - 2]
                val priorRetirementDigest = priorSlot.retiredByDigest
                    ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                if (challenge.body.previousUnsignedRetirementDigest?.value != priorRetirementDigest) {
                    selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
                }
                val priorRetirement = readRetirementLocked(priorSlot.index)
                requireSameRetainedOrigin(priorRetirement.record.body.origin, challenge.body.origin)
            }
            activeSlot
        }

        val challengeBytes = challenge.copyWireBytes()
        try {
            // Forced one-shot RESPONSE_SIGNING_INTENT precedes P-256 signing; an interrupted write
            // never silently overwrites or re-signs the same slot.
            writeArtifactExclusiveLocked(
                challengeFile(currentSlot.index),
                challengeBytes,
                LocalDevicePairingProfileV1.MAXIMUM_CHALLENGE_BYTES,
            )
            val intentSlot = currentSlot.copy(
                actionId = challenge.originalActionId.value,
                challengeDigest = challenge.challengeDigest.value,
                possessionDigest = null,
            )
            val slotsWithIntent = if (state.slots.any { it.index == intentSlot.index }) {
                state.slots.map { if (it.index == intentSlot.index) intentSlot else it }
            } else {
                state.slots + intentSlot
            }
            persistStateLocked(state.copy(slots = slotsWithIntent))

            val signature = signingKey.signDevicePairingPossession(challenge)
            val possession = try {
                LocalDevicePairingPossession.capture(challenge, signature)
            } finally {
                signature.fill(0)
            }
            val possessionBytes = possession.copyWireBytes()
            try {
                val possessionDigest = sha256(possessionBytes).value
                writeArtifactExclusiveLocked(
                    possessionFile(intentSlot.index),
                    possessionBytes,
                    LocalDevicePairingProfileV1.MAXIMUM_POSSESSION_BYTES,
                )
                val completedSlot = intentSlot.copy(possessionDigest = possessionDigest)
                val completedSlots = state.slots.map { if (it.index == completedSlot.index) completedSlot else it }
                persistStateLocked(state.copy(slots = completedSlots))
                possession
            } finally {
                possessionBytes.fill(0)
            }
        } finally {
            challengeBytes.fill(0)
        }
    }

    public fun recoverChallenge(originalPairingActionId: DomainId): LocalDevicePairingChallenge =
        lock.withFreshTargetLock {
            requireActiveLocked()
            val slot = state.slots.singleOrNull { it.actionId == originalPairingActionId.value }
                ?: selfOwnedFail(SelfOwnedInstallationFailureV1.UNAVAILABLE)
            readChallengeLocked(slot.index)
        }

    public fun recoverPossession(originalPairingActionId: DomainId): LocalDevicePairingPossession =
        lock.withFreshTargetLock {
            requireActiveLocked()
            val slot = state.slots.singleOrNull { it.actionId == originalPairingActionId.value && it.possessionDigest != null }
                ?: selfOwnedFail(SelfOwnedInstallationFailureV1.UNAVAILABLE)
            readPossessionLocked(slot.index)
        }

    public fun importApprovedMaster(transfer: LocalDevicePairingMasterTransfer): LocalDevicePairingApprovedMaster =
        lock.withFreshTargetLock {
            requireActiveLocked()
            val certificate = transfer.copyAuthorityCertificate()
            val rootAnnouncement = transfer.copyRootAnnouncement()
            try {
                val record = NativeDevicePairingWireV1.decodeApprovedCertificate(certificate)
                val actionId = record.body.originalActionId
                val activeSlot = state.slots.last()
                if (activeSlot.actionId != actionId.value ||
                    activeSlot.possessionDigest == null ||
                    activeSlot.retiredByDigest != null
                ) {
                    selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
                }
                val retainedChallenge = readChallengeLocked(activeSlot.index)
                val retainedPossession = readPossessionLocked(activeSlot.index)
                val approved = verifyApprovedMasterLocked(
                    record = record,
                    rootAnnouncement = rootAnnouncement,
                    retainedChallenge = retainedChallenge,
                    retainedPossession = retainedPossession,
                )
                if (activeSlot.approvedMasterImported) {
                    val existingCert = readArtifactLocked(
                        certificateFile(activeSlot.index),
                        LocalDevicePairingMasterTransfer.MAXIMUM_CERTIFICATE_BYTES,
                    ) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                    val existingRoot = readArtifactLocked(
                        rootAnnouncementFile(activeSlot.index),
                        SelfOwnedInstallationProfileV1.MAXIMUM_AUTHORITY_DOCUMENT_BYTES,
                    ) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                    try {
                        if (!existingCert.contentEquals(certificate) || !existingRoot.contentEquals(rootAnnouncement)) {
                            selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
                        }
                    } finally {
                        existingCert.fill(0)
                        existingRoot.fill(0)
                    }
                    return@withFreshTargetLock approved
                }
                writeArtifactExclusiveLocked(
                    certificateFile(activeSlot.index),
                    certificate,
                    LocalDevicePairingMasterTransfer.MAXIMUM_CERTIFICATE_BYTES,
                )
                writeArtifactExclusiveLocked(
                    rootAnnouncementFile(activeSlot.index),
                    rootAnnouncement,
                    SelfOwnedInstallationProfileV1.MAXIMUM_AUTHORITY_DOCUMENT_BYTES,
                )
                val updatedSlots = state.slots.map {
                    if (it.index == activeSlot.index) it.copy(approvedMasterImported = true) else it
                }
                persistStateLocked(state.copy(slots = updatedSlots))
                approved
            } finally {
                certificate.fill(0)
                rootAnnouncement.fill(0)
            }
        }

    public fun recoverApprovedMaster(originalPairingActionId: DomainId): LocalDevicePairingApprovedMaster =
        lock.withFreshTargetLock {
            requireActiveLocked()
            val slot = state.slots.singleOrNull {
                it.actionId == originalPairingActionId.value && it.approvedMasterImported
            } ?: selfOwnedFail(SelfOwnedInstallationFailureV1.UNAVAILABLE)
            readAndVerifyApprovedMasterWithRecordLocked(slot.index).first
        }

    public fun beginAfterKnownUnsigned(retirement: LocalDevicePairingUnsignedRetirement): LocalDevicePairingTargetReference =
        lock.withFreshTargetLock {
            requireActiveLocked()
            val current = state.slots.last()
            if (current.approvedMasterImported || current.retiredByDigest != null) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
            }
            if (current.challengeDigest != null && current.possessionDigest == null) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            if (state.slots.size >= LocalDevicePairingProfileV1.MAXIMUM_ACTIONS) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.CAPACITY_EXHAUSTED)
            }
            verifyTerminalRetirementLocked(retirement)
            requireChallengeMatchesOwnTargetLocked(retirement.originalChallenge, requireSdkMatch = false)
            if (current.index == 0) {
                if (retirement.record.body.previousUnsignedRetirementDigest != null) {
                    selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
                }
            } else {
                val priorSlot = state.slots[state.slots.size - 2]
                if (priorSlot.retiredByDigest != null) {
                    if (retirement.record.body.previousUnsignedRetirementDigest?.value != priorSlot.retiredByDigest) {
                        selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
                    }
                    val priorRetirement = readRetirementLocked(priorSlot.index)
                    requireSameRetainedOrigin(priorRetirement.record.body.origin, retirement.record.body.origin)
                } else if (current.readmission && priorSlot.approvedMasterImported) {
                    // Retiring an unsigned readmission slot whose predecessor is an approved Master:
                    // previousUnsignedRetirementDigest is legitimately null, while origin continuity must hold.
                    if (retirement.record.body.previousUnsignedRetirementDigest != null) {
                        selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
                    }
                    val (_, priorApprovedRecord) = readAndVerifyApprovedMasterWithRecordLocked(priorSlot.index)
                    requireSameRetainedOrigin(priorApprovedRecord.body.origin, retirement.record.body.origin)
                } else {
                    selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                }
            }
            if (current.actionId == null) {
                // Unresponded slot: terminal retirement must carry no target possession.
                if (retirement.record.possession != null) {
                    selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
                }
            } else {
                if (current.actionId != retirement.originalActionId.value) {
                    selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
                }
                val retainedChallenge = readChallengeLocked(current.index)
                val retainedBytes = retainedChallenge.copyWireBytes()
                val retiredChallengeBytes = retirement.originalChallenge.copyWireBytes()
                try {
                    if (!retainedBytes.contentEquals(retiredChallengeBytes)) {
                        selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
                    }
                } finally {
                    retainedBytes.fill(0)
                    retiredChallengeBytes.fill(0)
                }
                retirement.record.possession?.let { retiredPossession ->
                    val retainedPossession = readPossessionLocked(current.index)
                    val ownPossessionBytes = retainedPossession.copyWireBytes()
                    try {
                        if (!retiredPossession.same(ownPossessionBytes)) {
                            selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
                        }
                    } finally {
                        ownPossessionBytes.fill(0)
                    }
                }
            }
            val retirementBytes = retirement.copyWireBytes()
            try {
                writeArtifactExclusiveLocked(
                    retirementFile(current.index),
                    retirementBytes,
                    LocalDevicePairingProfileV1.MAXIMUM_RETIREMENT_BYTES,
                )
            } finally {
                retirementBytes.fill(0)
            }
            val dispositionDigest = retirement.dispositionDigest.value
            val retiredCurrent = current.copy(
                actionId = current.actionId ?: retirement.originalActionId.value,
                retiredByDigest = dispositionDigest,
            )
            val nextResponseId = nextDistinctIdLocked(setOf(retirement.originalActionId))
            val nextSlot = IosFreshResponseSlotStateV1(
                index = current.index + 1,
                responseId = nextResponseId.value,
            )
            val updatedSlots = state.slots.dropLast(1) + retiredCurrent + nextSlot
            persistStateLocked(state.copy(slots = updatedSlots))
            referenceForSlotLocked(nextSlot)
        }

    public fun recoverAfterKnownUnsigned(retirement: LocalDevicePairingUnsignedRetirement): LocalDevicePairingTargetReference =
        lock.withFreshTargetLock {
            requireActiveLocked()
            verifyTerminalRetirementLocked(retirement)
            val dispositionDigest = retirement.dispositionDigest.value
            val retired = state.slots.singleOrNull {
                it.actionId == retirement.originalActionId.value && it.retiredByDigest == dispositionDigest
            } ?: selfOwnedFail(SelfOwnedInstallationFailureV1.UNAVAILABLE)
            val persisted = readRetirementLocked(retired.index)
            val persistedBytes = persisted.copyWireBytes()
            val suppliedBytes = retirement.copyWireBytes()
            try {
                if (!persistedBytes.contentEquals(suppliedBytes)) {
                    selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
                }
            } finally {
                persistedBytes.fill(0)
                suppliedBytes.fill(0)
            }
            val successor = state.slots.singleOrNull { it.index == retired.index + 1 }
                ?: selfOwnedFail(SelfOwnedInstallationFailureV1.UNAVAILABLE)
            if (successor.challengeDigest != null && successor.possessionDigest == null) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            referenceForSlotLocked(successor)
        }

    /**
     * Opens an independent [IosPairedClientJournalCustody] for this verified approved pairing action
     * BEFORE the target is closed during RPC handoff.
     *
     * Enforces one-shot enrollment discipline: `allowCreate = true` (`ENROLL`) is accepted at most
     * once per target and persists `credentialJournalEnrolledActionId`; `allowCreate = false`
     * (`REOPEN` / `RECOVER`) requires prior enrollment and opens existing custody only.
     */
    public fun openPairedClientJournalCustody(
        originalPairingActionId: DomainId,
        allowCreate: Boolean,
    ): IosPairedClientJournalCustody = lock.withFreshTargetLock {
        requireActiveLocked()
        // Verify this action is genuinely approved before issuing independent journal custody.
        recoverApprovedMaster(originalPairingActionId)
        if (allowCreate) {
            if (state.credentialJournalEnrolledActionId != null) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.ALREADY_ENROLLED)
            }
            val journalsLaneParent = "${containerBase.trimEnd('/')}/$JOURNALS_LANE_DIR"
            val journalsSlotRoot = IosPrivateNamespaceLease.slotDirectoryPath(journalsLaneParent, composition)
            if (NSFileManager.defaultManager.fileExistsAtPath(journalsSlotRoot)) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.ALREADY_ENROLLED)
            }
            // Durably consume the one-shot enrollment slot BEFORE creating the journal directory or Keychain key.
            persistStateLocked(state.copy(credentialJournalEnrolledActionId = originalPairingActionId.value))
            openJournalCustodyInternal(
                composition = composition,
                targetBinding = targetBinding,
                containerBase = containerBase,
                appIdGroup = appIdGroup,
                allowCreate = true,
                isSimulatorFixture = isSimulatorFixture,
            )
        } else {
            val enrolled = state.credentialJournalEnrolledActionId
            if (enrolled == null) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.UNAVAILABLE)
            }
            // Allow reopen for the enrolled action or a verified readmission slot on this same target.
            if (enrolled != originalPairingActionId.value &&
                state.slots.none { it.actionId == originalPairingActionId.value && it.approvedMasterImported }
            ) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
            }
            openJournalCustodyInternal(
                composition = composition,
                targetBinding = targetBinding,
                containerBase = containerBase,
                appIdGroup = appIdGroup,
                allowCreate = false,
                isSimulatorFixture = isSimulatorFixture,
            )
        }
    }

    override suspend fun recoverSdkOriginalData(): LocalOriginalPairingTargetResult<LocalDevicePairingSdkOriginal> =
        try {
            lock.withFreshTargetLock {
                requireActiveLocked()
                val sdk = sdkIdentityLocked()
                val deviceName = state.exactDeviceName
                if (sdk == null || deviceName == null) {
                    LocalOriginalPairingTargetResult.Unavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
                } else {
                    LocalOriginalPairingTargetResult.Value(LocalDevicePairingSdkOriginal(sdk, deviceName))
                }
            }
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            LocalOriginalPairingTargetResult.Unavailable(refusalReason(failure))
        }

    override suspend fun recoverApprovedMasterData(
        originalPairingActionId: DomainId,
    ): LocalOriginalPairingTargetResult<LocalDevicePairingApprovedMaster> =
        try {
            LocalOriginalPairingTargetResult.Value(recoverApprovedMaster(originalPairingActionId))
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            LocalOriginalPairingTargetResult.Unavailable(refusalReason(failure))
        }

    override fun denyNewWork() {
        denied = true
    }

    override suspend fun close() {
        lock.withFreshTargetLock {
            if (closed) return@withFreshTargetLock
            denied = true
            var firstError: Throwable? = null
            fun step(block: () -> Unit) {
                try {
                    block()
                } catch (t: Throwable) {
                    if (firstError == null) firstError = t else if (firstError !== t) firstError!!.addSuppressed(t)
                }
            }
            step { signingKey.close() }
            step { storageKey.close() }
            step { lease.close() }
            if (firstError == null) {
                closed = true
                onConfirmedClose()
            } else {
                throw firstError!!
            }
        }
    }

    private fun readChallengeLocked(index: Int): LocalDevicePairingChallenge {
        val bytes = readArtifactLocked(challengeFile(index), LocalDevicePairingProfileV1.MAXIMUM_CHALLENGE_BYTES)
            ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        return try {
            LocalDevicePairingChallenge.decode(bytes)
        } finally {
            bytes.fill(0)
        }
    }

    private fun readPossessionLocked(index: Int): LocalDevicePairingPossession {
        val bytes = readArtifactLocked(possessionFile(index), LocalDevicePairingProfileV1.MAXIMUM_POSSESSION_BYTES)
            ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        return try {
            LocalDevicePairingPossession.decode(bytes)
        } finally {
            bytes.fill(0)
        }
    }

    private fun readRetirementLocked(index: Int): LocalDevicePairingUnsignedRetirement {
        val bytes = readArtifactLocked(retirementFile(index), LocalDevicePairingProfileV1.MAXIMUM_RETIREMENT_BYTES)
            ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        return try {
            LocalDevicePairingUnsignedRetirement.decode(bytes)
        } finally {
            bytes.fill(0)
        }
    }

    private fun readAndVerifyApprovedMasterWithRecordLocked(
        index: Int,
    ): Pair<LocalDevicePairingApprovedMaster, NativeDevicePairingRecordV1> {
        val certificate = readArtifactLocked(
            certificateFile(index),
            LocalDevicePairingMasterTransfer.MAXIMUM_CERTIFICATE_BYTES,
        ) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        val rootAnnouncement = readArtifactLocked(
            rootAnnouncementFile(index),
            SelfOwnedInstallationProfileV1.MAXIMUM_AUTHORITY_DOCUMENT_BYTES,
        ) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        return try {
            val record = NativeDevicePairingWireV1.decodeApprovedCertificate(certificate)
            val retainedChallenge = readChallengeLocked(index)
            val retainedPossession = readPossessionLocked(index)
            val approved = verifyApprovedMasterLocked(
                record = record,
                rootAnnouncement = rootAnnouncement,
                retainedChallenge = retainedChallenge,
                retainedPossession = retainedPossession,
            )
            approved to record
        } finally {
            certificate.fill(0)
            rootAnnouncement.fill(0)
        }
    }

    private fun verifyApprovedMasterLocked(
        record: NativeDevicePairingRecordV1,
        rootAnnouncement: ByteArray,
        retainedChallenge: LocalDevicePairingChallenge,
        retainedPossession: LocalDevicePairingPossession,
    ): LocalDevicePairingApprovedMaster {
        val check = NativeDevicePairingApprovedMasterPolicyV1.prepare(
            record = record,
            rootAnnouncement = rootAnnouncement,
            retainedChallenge = retainedChallenge,
            retainedPossession = retainedPossession,
        )
        if (check.identity.masterSdkOriginal.compositionProfile != compositionProfile) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        }
        val rootPoint = check.rootPoint.copyBytes()
        val rootMessage = check.rootMessage.copyBytes()
        val rootSignature = check.rootSignature.copyBytes()
        val endorsementMessage = check.endorsementMessage.copyBytes()
        val endorsementSignature = check.endorsementSignature.copyBytes()
        try {
            val rootOk = IosSelfOwnedSigningKey.verifyP256LowSP1363(rootPoint, rootMessage, rootSignature)
            val endorsementOk = IosSelfOwnedSigningKey.verifyP256LowSP1363(
                rootPoint,
                endorsementMessage,
                endorsementSignature,
            )
            if (!rootOk || !endorsementOk) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
        } finally {
            rootPoint.fill(0)
            rootMessage.fill(0)
            rootSignature.fill(0)
            endorsementMessage.fill(0)
            endorsementSignature.fill(0)
        }
        return LocalDevicePairingApprovedMaster(check.identity)
    }

    private fun verifyTerminalRetirementLocked(proof: LocalDevicePairingUnsignedRetirement) {
        val origin = proof.record.body.origin
        val rootBytes = proof.value.rootDocument.copyBytes()
        try {
            if (sha256(rootBytes) != origin.rootDocumentDigest) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
            }
            val root = SelfOwnedInstallationWireV1.decodeSigned(rootBytes)
                ?: selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
            if (root.role != SelfOwnedDocumentRoleV1.ROOT_ANNOUNCEMENT) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
            }
            val canonical = root.copyWireBytes()
            try {
                if (!canonical.contentEquals(rootBytes)) {
                    selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
                }
            } finally {
                canonical.fill(0)
            }
            val bodyBytes = root.body()
            val body = try {
                val decoded = SelfOwnedInstallationWireV1.decodeRoot(bodyBytes)
                val canonicalBody = SelfOwnedInstallationWireV1.encodeRoot(decoded)
                try {
                    if (!canonicalBody.contentEquals(bodyBytes)) {
                        selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
                    }
                } finally {
                    canonicalBody.fill(0)
                }
                decoded
            } finally {
                bodyBytes.fill(0)
            }
            val unsigned = root.body()
            val rootMessage = try {
                SelfOwnedInstallationWireV1.signingMessage(root.role, unsigned)
            } finally {
                unsigned.fill(0)
            }
            val point = body.rootPublicKey.copyBytes()
            val rootSignature = root.signature()
            val terminalMessage = NativeDevicePairingWireV1.retirementMessage(proof.record)
            val terminalSignature = proof.record.retirementEndorsement.copyBytes()
            try {
                if (body.rootId != origin.rootId ||
                    body.rootKeyId != origin.rootKeyId ||
                    body.organizationId != origin.coordinates.scope.organizationId ||
                    body.companyId != origin.coordinates.scope.companyId ||
                    body.bootstrapActionId != origin.foundingActionId ||
                    sha256(rootMessage).value != origin.rootFingerprint
                ) {
                    selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
                }
                val rootOk = IosSelfOwnedSigningKey.verifyP256LowSP1363(point, rootMessage, rootSignature)
                val terminalOk = IosSelfOwnedSigningKey.verifyP256LowSP1363(point, terminalMessage, terminalSignature)
                if (!rootOk || !terminalOk) {
                    selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
                }
            } finally {
                point.fill(0)
                rootMessage.fill(0)
                rootSignature.fill(0)
                terminalMessage.fill(0)
                terminalSignature.fill(0)
            }
        } finally {
            rootBytes.fill(0)
        }
    }

    private fun requireSameRetainedOrigin(before: NativeDevicePairingOriginV1, after: NativeDevicePairingOriginV1) {
        if (before != after.copy(
                preparationParent = before.preparationParent,
                preparationAnchorDigest = before.preparationAnchorDigest,
            )
        ) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        }
    }

    override fun toString(): String = "IosFreshDevicePairingTarget([REDACTED])"

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    public companion object {
        private const val LANE_DIR = "fresh-device-target-v1"
        private const val JOURNALS_LANE_DIR = "paired-client-journals-v1"
        private const val STATE_FILE = "ios-fresh-target.enc"
        private const val KEY_REF_FILE = "ios-fresh-target.keyref"
        private const val JOURNAL_KEY_REF_FILE = "ios-cli-journal.keyref"
        private const val STATE_AAD_PREFIX = "ukkera.ios.fresh-device-target/v1|"
        private const val ARTIFACT_AAD_PREFIX = "ukkera.ios.fresh-device-artifact/v1|"
        private const val MAXIMUM_STATE_PLAINTEXT_BYTES: Int =
            SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES - SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES
        private val activeLock = NSRecursiveLock()
        private val activeOwners = mutableSetOf<String>()

        private fun computeArtifactScope(preparationId: DomainId): String {
            val digest = sha256("ukkera.ios.fresh-device-artifacts/v1|${preparationId.value}".encodeToByteArray()).value
            return "pairing-${digest.take(32)}"
        }

        private fun challengeFile(index: Int): String = "slot-$index-challenge.enc"
        private fun possessionFile(index: Int): String = "slot-$index-possession.enc"
        private fun certificateFile(index: Int): String = "slot-$index-approval-cert.enc"
        private fun rootAnnouncementFile(index: Int): String = "slot-$index-root-announcement.enc"
        private fun retirementFile(index: Int): String = "slot-$index-retirement.enc"

        private fun expectedProtectionFor(isSimulatorFixture: Boolean): SelfOwnedKeyProtectionV1 =
            if (!isSimulatorFixture && iosInstalledIdentityPhysicalDeviceTarget) {
                SelfOwnedKeyProtectionV1.SECURE_HARDWARE
            } else {
                SelfOwnedKeyProtectionV1.OS_ISOLATED
            }

        /** Maps known pre-owner refusals; returns null for unknown/uncertain failures so callers keep custody locked. */
        public fun knownRefusalReason(failure: Throwable): SelfOwnedInstallationFailureV1? = when (failure) {
            is SelfOwnedFailureV1 -> failure.reason
            is IosSelfOwnedSigningKeyRefusalException -> failure.reason
            is IosKeychainEntitlementUnavailableException -> SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM
            is IllegalArgumentException -> SelfOwnedInstallationFailureV1.INVALID_INPUT
            else -> null
        }

        public fun refusalReason(failure: Throwable): SelfOwnedInstallationFailureV1 =
            knownRefusalReason(failure) ?: SelfOwnedInstallationFailureV1.STATE_UNCERTAIN

        /** Production fresh-device preparation; observes UIKit/bundle identity on Main before IO custody creation. */
        public suspend fun prepareProduction(
            composition: SelfOwnedIosCompositionNamespaceV1,
            expectedTarget: SelfOwnedIosActiveAppIdentityV2,
            scope: BranchScope,
            capabilities: Set<String>,
        ): IosFreshDevicePairingTarget {
            val binding = withContext(Dispatchers.Main.immediate) {
                acceptProductionIosTargetBindingOrFail(expectedTarget, allowEstablishMarker = true)
            }
            return withContext(Dispatchers.IO) {
                prepareInternal(
                    composition = composition,
                    targetBinding = binding,
                    containerBase = iosApplicationSupportBasePath(),
                    appIdGroup = expectedTarget.appIdGroup,
                    scope = scope,
                    capabilities = capabilities,
                    isSimulatorFixture = false,
                )
            }
        }

        /** Production existing-only reopen; observes UIKit/bundle identity on Main before IO custody reopen. */
        public suspend fun openExistingProduction(
            composition: SelfOwnedIosCompositionNamespaceV1,
            expectedTarget: SelfOwnedIosActiveAppIdentityV2,
        ): IosFreshDevicePairingTarget {
            val binding = withContext(Dispatchers.Main.immediate) {
                acceptProductionIosTargetBindingOrFail(expectedTarget, allowEstablishMarker = false)
            }
            return withContext(Dispatchers.IO) {
                openExistingInternal(
                    composition = composition,
                    targetBinding = binding,
                    containerBase = iosApplicationSupportBasePath(),
                    appIdGroup = expectedTarget.appIdGroup,
                    isSimulatorFixture = false,
                )
            }
        }

        public suspend fun prepareForSimulatorFixture(
            composition: SelfOwnedIosCompositionNamespaceV1,
            expectedTarget: SelfOwnedIosActiveAppIdentityV2,
            containerBase: String,
            scope: BranchScope,
            capabilities: Set<String>,
        ): IosFreshDevicePairingTarget {
            check(!iosInstalledIdentityPhysicalDeviceTarget) {
                "iOS simulator fixture fresh-device target is refused on physical iOS targets"
            }
            return withContext(Dispatchers.IO) {
                prepareInternal(
                    composition = composition,
                    targetBinding = SelfOwnedIosInstalledTargetBindingV1(expectedTarget),
                    containerBase = containerBase,
                    appIdGroup = null,
                    scope = scope,
                    capabilities = capabilities,
                    isSimulatorFixture = true,
                )
            }
        }

        public suspend fun openExistingForSimulatorFixture(
            composition: SelfOwnedIosCompositionNamespaceV1,
            expectedTarget: SelfOwnedIosActiveAppIdentityV2,
            containerBase: String,
        ): IosFreshDevicePairingTarget {
            check(!iosInstalledIdentityPhysicalDeviceTarget) {
                "iOS simulator fixture fresh-device target is refused on physical iOS targets"
            }
            return withContext(Dispatchers.IO) {
                openExistingInternal(
                    composition = composition,
                    targetBinding = SelfOwnedIosInstalledTargetBindingV1(expectedTarget),
                    containerBase = containerBase,
                    appIdGroup = null,
                    isSimulatorFixture = true,
                )
            }
        }

        /**
         * Purges a stale, NEVER-LINKED production iOS fresh-device pairing target directory.
         * Observes UIKit/bundle identity on Main, atomically reserves the target slot against
         * concurrent opens, and strictly refuses (`false`) if the target slot is active, if
         * `paired-client-journals-v1` exists, or if persisted state indicates any approved-Master
         * import or enrolled journal.
         */
        public suspend fun purgeUnlinkedProduction(
            composition: SelfOwnedIosCompositionNamespaceV1,
            expectedTarget: SelfOwnedIosActiveAppIdentityV2,
            appIdGroup: String? = expectedTarget.appIdGroup,
        ): Boolean {
            val targetBinding = withContext(Dispatchers.Main.immediate) {
                try {
                    acceptProductionIosTargetBindingOrFail(expectedTarget, allowEstablishMarker = false)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    null
                }
            } ?: return false
            return withContext(Dispatchers.IO) {
                purgeUnlinkedInternal(
                    composition = composition,
                    targetBinding = targetBinding,
                    containerBase = iosApplicationSupportBasePath(),
                    appIdGroup = appIdGroup,
                    isSimulatorFixture = false,
                )
            }
        }

        /** Purges a stale, NEVER-LINKED simulator-fixture fresh-device pairing target directory. */
        public suspend fun purgeUnlinkedForSimulatorFixture(
            composition: SelfOwnedIosCompositionNamespaceV1,
            expectedTarget: SelfOwnedIosActiveAppIdentityV2,
            containerBase: String,
        ): Boolean {
            check(!iosInstalledIdentityPhysicalDeviceTarget) {
                "iOS simulator fixture fresh-device target is refused on physical iOS targets"
            }
            return withContext(Dispatchers.IO) {
                purgeUnlinkedInternal(
                    composition = composition,
                    targetBinding = SelfOwnedIosInstalledTargetBindingV1(expectedTarget),
                    containerBase = containerBase,
                    appIdGroup = null,
                    isSimulatorFixture = true,
                )
            }
        }

        private fun purgeUnlinkedInternal(
            composition: SelfOwnedIosCompositionNamespaceV1,
            targetBinding: SelfOwnedIosInstalledTargetBindingV1,
            containerBase: String,
            appIdGroup: String?,
            isSimulatorFixture: Boolean,
        ): Boolean {
            val slotKey = "$containerBase|${composition.directoryLabel}|$LANE_DIR"
            val journalsSlotKey = "$containerBase|${composition.directoryLabel}|$JOURNALS_LANE_DIR"
            val reserved = activeLock.withFreshTargetLock {
                if (slotKey in activeOwners || journalsSlotKey in activeOwners) {
                    false
                } else {
                    activeOwners += slotKey
                    true
                }
            }
            if (!reserved) return false
            try {
                val fm = NSFileManager.defaultManager
                val journalsRoot = IosPrivateNamespaceLease.slotDirectoryPath("${containerBase.trimEnd('/')}/$JOURNALS_LANE_DIR", composition)
                if (fm.fileExistsAtPath(journalsRoot)) {
                    // Linked device has active paired-client journals — never purge.
                    return false
                }
                val laneParent = "${containerBase.trimEnd('/')}/$LANE_DIR"
                val slotRoot = IosPrivateNamespaceLease.slotDirectoryPath(laneParent, composition)
                if (!fm.fileExistsAtPath(slotRoot)) return true
                val keySalt = if (isSimulatorFixture) sha256(containerBase.encodeToByteArray()).value.take(12) else "prod"
                val storagePurpose = "ios-fresh-t-$keySalt"
                var unlinkedStorageKeyId: DomainId? = null
                var unlinkedSigningBinding: IosSelfOwnedSigningKeyBinding? = null
                // Inspect persisted state fail-closed: only treat the target as unlinked when the
                // namespace opens cleanly AND either STATE_FILE is genuinely absent or decrypts cleanly
                // with zero credential enrollment and zero approvedMasterImported slots. Any Keychain,
                // lease, protection, I/O, or decode error defaults to `true` (linked/uncertain) and refuses purge.
                val linked = runCatching {
                    val requireProtection = !isSimulatorFixture && iosInstalledIdentityPhysicalDeviceTarget
                    val lease = IosPrivateNamespaceLease.openExisting(
                        expectedTarget = targetBinding.target,
                        composition = composition,
                        containerBase = laneParent,
                        requireObservedFileProtection = requireProtection,
                    )
                    try {
                        val keyRefBytes = lease.readFile(KEY_REF_FILE, 128)
                        val resolvedStorageKeyId = if (keyRefBytes != null) {
                            DomainId(keyRefBytes.decodeToString().trim())
                        } else {
                            iosProfileKeyId(composition, "fresh-tgt-meta-$keySalt")
                        }
                        val sealed = lease.readFile(STATE_FILE, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
                        if (sealed == null) {
                            unlinkedStorageKeyId = resolvedStorageKeyId
                            false
                        } else {
                            val storageKey = IosSelfOwnedStorageKey.reopenExistingOnly(
                                composition = composition,
                                purpose = storagePurpose,
                                keyId = resolvedStorageKeyId,
                                appIdGroup = appIdGroup,
                            )
                            try {
                                val aad = "$STATE_AAD_PREFIX${composition.directoryLabel}|${targetBinding.target.bundleIdentifier}".encodeToByteArray()
                                val plain = storageKey.open(sealed, aad)
                                val parsed = try {
                                    iosFreshTargetJson.decodeFromString<IosFreshDevicePairingPersistedStateV1>(plain.decodeToString())
                                } finally {
                                    plain.fill(0)
                                }
                                val isLinked = parsed.credentialJournalEnrolledActionId != null ||
                                    parsed.slots.any { it.approvedMasterImported }
                                if (!isLinked) {
                                    unlinkedStorageKeyId = resolvedStorageKeyId
                                    unlinkedSigningBinding = IosSelfOwnedSigningKeyBinding(
                                        composition = composition,
                                        rootId = DomainId(parsed.preparationId),
                                        signingKeyId = DomainId(parsed.keyId),
                                        appIdGroup = appIdGroup,
                                    )
                                }
                                isLinked
                            } finally {
                                runCatching { storageKey.close() }
                            }
                        }
                    } finally {
                        runCatching { lease.close() }
                    }
                }.getOrDefault(true)
                if (linked) return false
                // Delete unlinked Keychain signingKey and storageKey BEFORE removing the slot directory;
                // any unexpected Keychain deletion failure fails closed without stranding orphaned keys.
                return runCatching {
                    unlinkedSigningBinding?.let { IosSelfOwnedSigningKey.deleteExistingIfPresent(it) }
                    unlinkedStorageKeyId?.let {
                        IosSelfOwnedStorageKey.deleteExistingIfPresent(
                            composition = composition,
                            purpose = storagePurpose,
                            keyId = it,
                            appIdGroup = appIdGroup,
                        )
                    }
                    fm.removeItemAtPath(slotRoot, null)
                }.getOrDefault(false)
            } finally {
                releaseSlot(slotKey)
            }
        }

        private fun prepareInternal(
            composition: SelfOwnedIosCompositionNamespaceV1,
            targetBinding: SelfOwnedIosInstalledTargetBindingV1,
            containerBase: String,
            appIdGroup: String?,
            scope: BranchScope,
            capabilities: Set<String>,
            isSimulatorFixture: Boolean,
        ): IosFreshDevicePairingTarget {
            val sortedCaps = capabilities.sorted()
            if (sortedCaps.size > ProtectedLocalStorageFormat.MAX_DEVICE_CAPABILITIES || sortedCaps.any { code ->
                    code.length !in 1..ProtectedLocalStorageFormat.MAX_DEVICE_CAPABILITY_BYTES ||
                        code.any { it !in 'a'..'z' && it !in 'A'..'Z' && it !in '0'..'9' && it !in "._-" }
                }
            ) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
            }
            val laneParentPreview = "${containerBase.trimEnd('/')}/$LANE_DIR"
            val existingSlotRoot = IosPrivateNamespaceLease.slotDirectoryPath(laneParentPreview, composition)
            if (NSFileManager.defaultManager.fileExistsAtPath(existingSlotRoot)) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.ALREADY_ENROLLED)
            }
            val slotKey = "$containerBase|${composition.directoryLabel}|$LANE_DIR"
            claimSlot(slotKey)
            var lease: IosPrivateNamespaceLease? = null
            var storageKey: IosSelfOwnedStorageKey? = null
            var signingKey: IosSelfOwnedSigningKey? = null
            var createdStorageKeyId: DomainId? = null
            var createdSigningBinding: IosSelfOwnedSigningKeyBinding? = null
            val keySalt = if (isSimulatorFixture) sha256(containerBase.encodeToByteArray()).value.take(12) else "prod"
            val storagePurpose = "ios-fresh-t-$keySalt"
            var statePersisted = false
            try {
                val laneParent = iosEnsureDir(containerBase, LANE_DIR)
                val requireProtection = !isSimulatorFixture && iosInstalledIdentityPhysicalDeviceTarget
                lease = IosPrivateNamespaceLease.createNew(
                    expectedTarget = targetBinding.target,
                    composition = composition,
                    containerBase = laneParent,
                    requireObservedFileProtection = requireProtection,
                )
                // Allocate a fresh random Keychain key ID per new pairing slot so orphaned Keychain
                // items from a prior pre-persistence failure or app reinstall never collide with
                // fresh device registration on physical iPhones.
                val storageKeyId = DomainId.random()
                createdStorageKeyId = storageKeyId
                storageKey = IosSelfOwnedStorageKey.createNew(
                    composition = composition,
                    purpose = storagePurpose,
                    keyId = storageKeyId,
                    appIdGroup = appIdGroup,
                )
                val forbidden = setOf(scope.organizationId, scope.companyId, scope.branchId)
                val ids = mutableListOf<DomainId>()
                while (ids.size < 4) {
                    val candidate = DomainId.random()
                    if (candidate !in forbidden && candidate !in ids) ids += candidate
                }
                val preparationId = ids[0]
                val deviceId = ids[1]
                val keyId = ids[2]
                val responseId = ids[3]
                val protection = expectedProtectionFor(isSimulatorFixture)
                val signingBinding = IosSelfOwnedSigningKeyBinding(
                    composition = composition,
                    rootId = preparationId,
                    signingKeyId = keyId,
                    appIdGroup = appIdGroup,
                )
                createdSigningBinding = signingBinding
                signingKey = IosSelfOwnedSigningKey.createAfterForcedIntent(
                    binding = signingBinding,
                    protection = protection,
                )
                val publicPoint = signingKey.uncompressedPublicPoint()
                val initialState = try {
                    val admission = LocalDeviceAdmission(
                        scope = scope,
                        deviceId = deviceId,
                        revision = Revision(0),
                        admitted = true,
                        publicKeyIdentifier = keyId.value,
                        publicFingerprint = sha256(publicPoint).value,
                        capabilities = sortedCaps.toSet(),
                    )
                    val descriptor = LocalDevicePairingTargetDescriptor.capture(admission, keyId, publicPoint)
                    val descriptorBytes = descriptor.copyWireBytes()
                    try {
                        IosFreshDevicePairingPersistedStateV1(
                            preparationId = preparationId.value,
                            deviceId = deviceId.value,
                            keyId = keyId.value,
                            organizationId = scope.organizationId.value,
                            companyId = scope.companyId.value,
                            branchId = scope.branchId.value,
                            capabilities = sortedCaps,
                            protection = protection.name,
                            publicPointHex = IosP256LowS.bytesToHex(publicPoint),
                            descriptorHex = IosP256LowS.bytesToHex(descriptorBytes),
                            slots = listOf(IosFreshResponseSlotStateV1(index = 0, responseId = responseId.value)),
                        )
                    } finally {
                        descriptorBytes.fill(0)
                    }
                } finally {
                    publicPoint.fill(0)
                }
                val aad = "$STATE_AAD_PREFIX${composition.directoryLabel}|${targetBinding.target.bundleIdentifier}".encodeToByteArray()
                val encoded = iosFreshTargetJson.encodeToString(initialState).encodeToByteArray()
                try {
                    require(encoded.size <= MAXIMUM_STATE_PLAINTEXT_BYTES) {
                        "Initial iOS fresh-device target state exceeds bounded plaintext size"
                    }
                    val sealed = storageKey.seal(encoded, aad)
                    lease.replaceFileAtomic(KEY_REF_FILE, storageKeyId.value.encodeToByteArray(), 128)
                    lease.replaceFileAtomic(STATE_FILE, sealed, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
                    statePersisted = true
                } finally {
                    encoded.fill(0)
                }
                return IosFreshDevicePairingTarget(
                    composition = composition,
                    targetBinding = targetBinding,
                    containerBase = containerBase,
                    appIdGroup = appIdGroup,
                    isSimulatorFixture = isSimulatorFixture,
                    lease = lease,
                    storageKey = storageKey,
                    signingKey = signingKey,
                    state = initialState,
                    stateAad = aad,
                    onConfirmedClose = { releaseSlot(slotKey) },
                )
            } catch (failure: Throwable) {
                PosDiag.warn(
                    component = "ios.fresh_target",
                    event = "prepare_failed",
                    fields = mapOf("statePersisted" to statePersisted.toString(), "simulator" to isSimulatorFixture.toString()),
                    error = failure,
                )
                runCatching { signingKey?.close() }
                runCatching { storageKey?.close() }
                runCatching { lease?.close() }
                // Clean up unlinked Keychain keys and partial slot directory if STATE_FILE was
                // never persisted, so a transient pre-persistence failure never strands orphaned
                // Keychain items or bricks retries with ALREADY_ENROLLED.
                if (!statePersisted) {
                    createdSigningBinding?.let { binding ->
                        runCatching { IosSelfOwnedSigningKey.deleteExistingIfPresent(binding) }
                    }
                    createdStorageKeyId?.let { keyId ->
                        runCatching {
                            IosSelfOwnedStorageKey.deleteExistingIfPresent(
                                composition = composition,
                                purpose = storagePurpose,
                                keyId = keyId,
                                appIdGroup = appIdGroup,
                            )
                        }
                    }
                    runCatching { NSFileManager.defaultManager.removeItemAtPath(existingSlotRoot, null) }
                }
                releaseSlot(slotKey)
                throw failure
            }
        }

        private fun openExistingInternal(
            composition: SelfOwnedIosCompositionNamespaceV1,
            targetBinding: SelfOwnedIosInstalledTargetBindingV1,
            containerBase: String,
            appIdGroup: String?,
            isSimulatorFixture: Boolean,
        ): IosFreshDevicePairingTarget {
            val laneParent = "${containerBase.trimEnd('/')}/$LANE_DIR"
            val slotRoot = IosPrivateNamespaceLease.slotDirectoryPath(laneParent, composition)
            if (!NSFileManager.defaultManager.fileExistsAtPath(laneParent) ||
                !NSFileManager.defaultManager.fileExistsAtPath(slotRoot)
            ) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.UNAVAILABLE)
            }
            val slotKey = "$containerBase|${composition.directoryLabel}|$LANE_DIR"
            claimSlot(slotKey)
            var lease: IosPrivateNamespaceLease? = null
            var storageKey: IosSelfOwnedStorageKey? = null
            var signingKey: IosSelfOwnedSigningKey? = null
            try {
                val requireProtection = !isSimulatorFixture && iosInstalledIdentityPhysicalDeviceTarget
                lease = IosPrivateNamespaceLease.openExisting(
                    expectedTarget = targetBinding.target,
                    composition = composition,
                    containerBase = laneParent,
                    requireObservedFileProtection = requireProtection,
                )
                val keySalt = if (isSimulatorFixture) sha256(containerBase.encodeToByteArray()).value.take(12) else "prod"
                val keyRefBytes = lease.readFile(KEY_REF_FILE, 128)
                val storageKeyId = if (keyRefBytes != null) {
                    runCatching { DomainId(keyRefBytes.decodeToString().trim()) }
                        .getOrElse { selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN) }
                } else {
                    iosProfileKeyId(composition, "fresh-tgt-meta-$keySalt")
                }
                storageKey = IosSelfOwnedStorageKey.reopenExistingOnly(
                    composition = composition,
                    purpose = "ios-fresh-t-$keySalt",
                    keyId = storageKeyId,
                    appIdGroup = appIdGroup,
                )
                val aad = "$STATE_AAD_PREFIX${composition.directoryLabel}|${targetBinding.target.bundleIdentifier}".encodeToByteArray()
                val sealed = lease.readFile(STATE_FILE, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
                    ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                val plain = storageKey.open(sealed, aad)
                val state = try {
                    iosFreshTargetJson.decodeFromString<IosFreshDevicePairingPersistedStateV1>(plain.decodeToString())
                } finally {
                    plain.fill(0)
                }
                if (state.slots.isEmpty()) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                val requiredProtection = expectedProtectionFor(isSimulatorFixture)
                val persistedProtection = runCatching { SelfOwnedKeyProtectionV1.valueOf(state.protection) }.getOrNull()
                if (persistedProtection != requiredProtection) {
                    selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
                }
                val expectedPoint = IosP256LowS.hexToBytes(state.publicPointHex)
                signingKey = try {
                    IosSelfOwnedSigningKey.reopenExistingOnly(
                        binding = IosSelfOwnedSigningKeyBinding(
                            composition = composition,
                            rootId = DomainId(state.preparationId),
                            signingKeyId = DomainId(state.keyId),
                            appIdGroup = appIdGroup,
                        ),
                        protection = requiredProtection,
                        expectedPublicPoint = expectedPoint,
                    )
                } finally {
                    expectedPoint.fill(0)
                }
                return IosFreshDevicePairingTarget(
                    composition = composition,
                    targetBinding = targetBinding,
                    containerBase = containerBase,
                    appIdGroup = appIdGroup,
                    isSimulatorFixture = isSimulatorFixture,
                    lease = lease,
                    storageKey = storageKey,
                    signingKey = signingKey,
                    state = state,
                    stateAad = aad,
                    onConfirmedClose = { releaseSlot(slotKey) },
                )
            } catch (failure: Throwable) {
                PosDiag.warn(
                    component = "ios.fresh_target",
                    event = "open_existing_failed",
                    fields = mapOf("simulator" to isSimulatorFixture.toString()),
                    error = failure,
                )
                runCatching { signingKey?.close() }
                runCatching { storageKey?.close() }
                runCatching { lease?.close() }
                releaseSlot(slotKey)
                throw failure
            }
        }

        private fun openJournalCustodyInternal(
            composition: SelfOwnedIosCompositionNamespaceV1,
            targetBinding: SelfOwnedIosInstalledTargetBindingV1,
            containerBase: String,
            appIdGroup: String?,
            allowCreate: Boolean,
            isSimulatorFixture: Boolean,
        ): IosPairedClientJournalCustody {
            val laneParent = "${containerBase.trimEnd('/')}/$JOURNALS_LANE_DIR"
            val slotRoot = IosPrivateNamespaceLease.slotDirectoryPath(laneParent, composition)
            if (allowCreate) {
                if (NSFileManager.defaultManager.fileExistsAtPath(slotRoot)) {
                    selfOwnedFail(SelfOwnedInstallationFailureV1.ALREADY_ENROLLED)
                }
            } else {
                if (!NSFileManager.defaultManager.fileExistsAtPath(laneParent) ||
                    !NSFileManager.defaultManager.fileExistsAtPath(slotRoot)
                ) {
                    selfOwnedFail(SelfOwnedInstallationFailureV1.UNAVAILABLE)
                }
            }
            val slotKey = "$containerBase|${composition.directoryLabel}|$JOURNALS_LANE_DIR"
            claimSlot(slotKey)
            var lease: IosPrivateNamespaceLease? = null
            var storageKey: IosSelfOwnedStorageKey? = null
            var journalKeyRefPersisted = false
            try {
                val requireProtection = !isSimulatorFixture && iosInstalledIdentityPhysicalDeviceTarget
                val keySalt = if (isSimulatorFixture) sha256(containerBase.encodeToByteArray()).value.take(12) else "prod"
                val purpose = "ios-cli-j-$keySalt"
                if (allowCreate) {
                    val keyId = DomainId.random()
                    val ensuredParent = iosEnsureDir(containerBase, JOURNALS_LANE_DIR)
                    lease = IosPrivateNamespaceLease.createNew(
                        expectedTarget = targetBinding.target,
                        composition = composition,
                        containerBase = ensuredParent,
                        requireObservedFileProtection = requireProtection,
                    )
                    storageKey = IosSelfOwnedStorageKey.createNew(
                        composition = composition,
                        purpose = purpose,
                        keyId = keyId,
                        appIdGroup = appIdGroup,
                    )
                    lease.replaceFileAtomic(JOURNAL_KEY_REF_FILE, keyId.value.encodeToByteArray(), 128)
                    journalKeyRefPersisted = true
                } else {
                    lease = IosPrivateNamespaceLease.openExisting(
                        expectedTarget = targetBinding.target,
                        composition = composition,
                        containerBase = laneParent,
                        requireObservedFileProtection = requireProtection,
                    )
                    val keyRefBytes = lease.readFile(JOURNAL_KEY_REF_FILE, 128)
                    val keyId = if (keyRefBytes != null) {
                        runCatching { DomainId(keyRefBytes.decodeToString().trim()) }
                            .getOrElse { selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN) }
                    } else {
                        iosProfileKeyId(composition, "paired-cli-j-$keySalt")
                    }
                    storageKey = IosSelfOwnedStorageKey.reopenExistingOnly(
                        composition = composition,
                        purpose = purpose,
                        keyId = keyId,
                        appIdGroup = appIdGroup,
                    )
                }
                return IosPairedClientJournalCustody(
                    storageKey = storageKey,
                    isSimulatorFixture = isSimulatorFixture,
                    lease = lease,
                    onConfirmedClose = { releaseSlot(slotKey) },
                )
            } catch (failure: Throwable) {
                runCatching { storageKey?.close() }
                runCatching { lease?.close() }
                if (allowCreate && !journalKeyRefPersisted) {
                    runCatching { NSFileManager.defaultManager.removeItemAtPath(slotRoot, null) }
                }
                releaseSlot(slotKey)
                throw failure
            }
        }

        private fun claimSlot(slotKey: String) {
            val acquired = activeLock.withFreshTargetLock {
                if (slotKey in activeOwners) false else {
                    activeOwners += slotKey
                    true
                }
            }
            if (!acquired) selfOwnedFail(SelfOwnedInstallationFailureV1.BUSY)
        }

        private fun releaseSlot(slotKey: String) {
            activeLock.withFreshTargetLock {
                activeOwners.remove(slotKey)
            }
        }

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

        private fun iosEnsureDir(parent: String, child: String): String {
            val path = "${parent.trimEnd('/')}/$child"
            val ok = NSFileManager.defaultManager.createDirectoryAtPath(
                path = path,
                withIntermediateDirectories = true,
                attributes = null,
                error = null,
            )
            check(ok) { "Failed to create iOS fresh-device target directory" }
            return path
        }

        private fun acceptProductionIosTargetBindingOrFail(
            expectedTarget: SelfOwnedIosActiveAppIdentityV2,
            allowEstablishMarker: Boolean,
        ): SelfOwnedIosInstalledTargetBindingV1 {
            if (allowEstablishMarker) {
                when (IosInstalledApplicationIdentity.captureMarker(expectedTarget)) {
                    is SelfOwnedInstalledIdentityResultV2.Data -> Unit
                    is SelfOwnedInstalledIdentityResultV2.Refused -> {
                        val established = IosInstalledApplicationIdentity.establishMarkerForInstallation(expectedTarget)
                        if (established is SelfOwnedInstalledIdentityResultV2.Refused) {
                            selfOwnedFail(
                                if (established.code == SelfOwnedInstalledIdentityRefusalV2.REFUSE_UNSUPPORTED_CONTEXT) {
                                    SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM
                                } else {
                                    SelfOwnedInstallationFailureV1.INVALID_APPLICATION
                                },
                            )
                        }
                    }
                }
            }
            return when (val accepted = IosInstalledApplicationIdentity.acceptActiveAppTargetBinding(expectedTarget)) {
                is SelfOwnedInstalledIdentityResultV2.Data -> accepted.value
                is SelfOwnedInstalledIdentityResultV2.Refused -> selfOwnedFail(
                    if (accepted.code == SelfOwnedInstalledIdentityRefusalV2.REFUSE_UNSUPPORTED_CONTEXT) {
                        SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM
                    } else {
                        SelfOwnedInstallationFailureV1.INVALID_APPLICATION
                    },
                )
            }
        }
    }
}
