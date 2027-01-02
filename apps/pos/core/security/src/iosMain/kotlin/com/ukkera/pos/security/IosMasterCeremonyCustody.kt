package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.core.PeerId
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import platform.Foundation.NSRecursiveLock

private val iosCeremonyJson = Json { ignoreUnknownKeys = false; encodeDefaults = true }

private inline fun <T> NSRecursiveLock.withCeremonyLock(block: () -> T): T {
    lock()
    return try {
        block()
    } finally {
        unlock()
    }
}

/**
 * Snapshot of the live iOS Master installation & history anchor used to bind new pairing,
 * employee enrollment, and employee policy activation ceremonies.
 */
public data class IosMasterCeremonyAnchor(
    public val installationRequestId: DomainId,
    public val installationDefinitionDigest: PayloadDigest,
    public val installationReceiptDigest: PayloadDigest,
    public val installationGenesisDigest: PayloadDigest,
    public val authorityEpoch: Revision,
    public val historySequence: Long,
    public val historyDigest: PayloadDigest,
) {
    internal fun recordedHead(): NativeHistoryRecordedHeadV2 {
        val seq = historySequence.coerceAtLeast(1L)
        return NativeHistoryRecordedHeadV2(
            historySequence = seq,
            historyDigest = historyDigest,
            installationGenesisDigest = installationGenesisDigest,
            commandEpoch = authorityEpoch.value,
            commandSequence = 0L,
            commandDigest = installationReceiptDigest,
            roleCommitment = installationDefinitionDigest,
            recoveryCommitment = installationGenesisDigest,
        )
    }
}

@Serializable
private data class IosDeviceAdmissionEntryV1(
    val actionId: String,
    val requestId: String,
    val deviceId: String,
    val admitted: Boolean,
    val eventId: String? = null,
)

@Serializable
private data class IosDeviceAdmissionLedgerV1(
    val entries: List<IosDeviceAdmissionEntryV1> = emptyList(),
)

/**
 * Genuine Keychain-sealed iOS Master device-pairing ledger (Option 2 / 5-platform parity).
 *
 * Uses the exact shared [NativeDevicePairingWireV1] records, challenges, possession proofs,
 * canonical root endorsements, and known-unsigned terminal retirements so Windows, macOS,
 * Linux, Android, and iOS Clients verify iOS Master pairing certificates identically through
 * [NativeDevicePairingApprovedMasterPolicyV1].
 */
@OptIn(ExperimentalForeignApi::class)
public class IosMasterDevicePairingCustody(
    private val custody: IosOriginalTargetCustody,
    private val boot: IosOriginalBootSession,
    private val bootId: DomainId,
    private val issuerContextId: DomainId,
) {
    private val lock = NSRecursiveLock()
    private val ledgerScope: String =
        "pairing-" + sha256("ukkera.ios.master.device-pairing-ledger/v1|${custody.coordinates.installationId.value}".encodeToByteArray()).value.take(32)
    private val ledgerAad =
        "ukkera.ios.master.device-pairing-ledger/v1|${custody.composition.directoryLabel}|${custody.coordinates.installationId.value}".encodeToByteArray()
    private val admissionAad =
        "ukkera.ios.master.device-admission-ledger/v1|${custody.composition.directoryLabel}|${custody.coordinates.installationId.value}".encodeToByteArray()

    private fun readStateLocked(): NativeDevicePairingStateV1? {
        custody.assertContinuity()
        val sealed = custody.lease.readJournalFile(ledgerScope, LEDGER_FILE, MAX_SEALED_BYTES) ?: return null
        val plain = custody.storageKey.openJournal(sealed, ledgerAad, MAX_PLAINTEXT_BYTES)
        return try {
            NativeDevicePairingWireV1.decode(plain)
        } finally {
            plain.fill(0)
        }
    }

    private fun writeStateLocked(previous: NativeDevicePairingStateV1?, next: NativeDevicePairingStateV1) {
        custody.assertContinuity()
        NativeDevicePairingWireV1.validateTransition(previous, next)
        val plain = NativeDevicePairingWireV1.encodeWithCompletionCapacity(next)
        try {
            val sealed = custody.storageKey.sealJournal(plain, ledgerAad, MAX_PLAINTEXT_BYTES)
            custody.lease.replaceJournalFileAtomic(ledgerScope, LEDGER_FILE, sealed, MAX_SEALED_BYTES)
        } finally {
            plain.fill(0)
        }
    }

    private fun readAdmissionsLocked(): IosDeviceAdmissionLedgerV1 {
        custody.assertContinuity()
        val sealed = custody.lease.readFile(ADMISSION_FILE, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
            ?: return IosDeviceAdmissionLedgerV1()
        val plain = custody.storageKey.open(sealed, admissionAad)
        return try {
            iosCeremonyJson.decodeFromString<IosDeviceAdmissionLedgerV1>(plain.decodeToString())
        } finally {
            plain.fill(0)
        }
    }

    private fun writeAdmissionsLocked(ledger: IosDeviceAdmissionLedgerV1) {
        custody.assertContinuity()
        val plain = iosCeremonyJson.encodeToString(ledger).encodeToByteArray()
        try {
            val sealed = custody.storageKey.seal(plain, admissionAad)
            custody.lease.replaceFileAtomic(ADMISSION_FILE, sealed, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
        } finally {
            plain.fill(0)
        }
    }

    private fun rootAnnouncementDoc(): SelfOwnedSignedDocumentV1 {
        val raw = custody.copyRootDocumentBytes()
        return try {
            checkNotNull(SelfOwnedInstallationWireV1.decodeSigned(raw)) {
                "iOS Master persisted root announcement is invalid"
            }
        } finally {
            raw.fill(0)
        }
    }

    private fun currentOrigin(anchor: IosMasterCeremonyAnchor): NativeDevicePairingOriginV1 {
        val alloc = custody.allocationCommitment
        val human = custody.humanReference
        return NativeDevicePairingOriginV1(
            coordinates = custody.coordinates,
            allocationDigest = alloc.digest,
            bindingDigest = alloc.originalNativeBindingDigest,
            installationRequestId = anchor.installationRequestId,
            installationDefinitionDigest = anchor.installationDefinitionDigest,
            installationReceiptDigest = anchor.installationReceiptDigest,
            authorityEpoch = anchor.authorityEpoch,
            preparationParent = anchor.recordedHead(),
            preparationAnchorDigest = anchor.historyDigest,
            rootId = human.rootId,
            rootKeyId = human.rootKeyId,
            rootDocumentDigest = human.rootDocumentDigest,
            foundingActionId = human.foundingActionId,
            headAuthorityId = human.headAuthorityId,
            headEnrollmentId = human.headEnrollmentId,
            rootFingerprint = custody.rootFingerprint,
        )
    }

    public fun prepare(
        requested: LocalDevicePairingDefinition,
        anchor: IosMasterCeremonyAnchor,
    ): LocalCompanyAuthorityResult<LocalDevicePairingAction> = lock.withCeremonyLock {
        if (!custody.isNewCeremoniesAllowed()) {
            return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN,
            )
        }
        try {
            val previous = readStateLocked()
            val origin = currentOrigin(anchor)
            val now = boot.elapsedMillis()
            val company = custody.companyAuthorityView
            val preparedHead = NativeDevicePairingHeadV1(
                companyName = company.companyName,
                headName = company.headName,
                headLogin = company.headLogin,
                accountRevision = company.headAccountRevision.value,
                credentialRevision = company.headCredentialRevision.value,
                retainedRevision = previous?.generation ?: 0L,
                osBootCount = 1,
                observation = LocalAuthenticationObservation(issuerContextId, MonotonicMoment(bootId, now)),
                deadlineElapsedMillis = now + CEREMONY_DEADLINE_MILLIS,
            )
            NativeDevicePairingWireV1.requireAppendCapacity(previous, requested, origin, preparedHead)

            // Determine predecessor link if the same target device was previously retired unsigned.
            val targetDeviceId = requested.target.admission.deviceId
            val priorForDevice = previous?.records?.lastOrNull {
                it.body.requested().target.admission.deviceId == targetDeviceId
            }
            val prevRetirementDigest = when {
                priorForDevice == null -> null
                priorForDevice.phase == LocalDevicePairingPhase.RETIRED_KNOWN_UNSIGNED ->
                    NativeDevicePairingWireV1.retirementLinkDigest(priorForDevice)
                priorForDevice.phase == LocalDevicePairingPhase.APPROVED && requested.readmission != null -> null
                else -> return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                    SelfOwnedInstallationFailureV1.CONFLICT,
                )
            }

            val existingIds = buildSet {
                addAll(origin.reservedOriginalIds())
                add(requested.request.requestId)
                add(requested.admission.deviceId)
                add(requested.target.keyId)
                requested.sdkIdentity?.let {
                    add(it.originalAcquisitionId)
                    add(it.originalPreparationId)
                }
                requested.masterSdkOriginal?.let { add(it.originalAcquisitionId) }
                previous?.records?.forEach { addAll(it.nativeIds()) }
            }
            var actionId = DomainId.random()
            while (actionId in existingIds) actionId = DomainId.random()

            val nonce = ByteArray(32)
            IosLocalAuthenticationEntropy.fill(nonce)
            val defBytes = requested.copyWireBytes()
            val body = try {
                NativeDevicePairingBodyV1(
                    originalActionId = actionId,
                    origin = origin,
                    definition = SelfOwnedOctetsV1(defBytes, LocalDevicePairingProfileV1.MAXIMUM_DEFINITION_BYTES),
                    preparedHead = preparedHead,
                    nonce = SelfOwnedOctetsV1(nonce, 32),
                    previousUnsignedRetirementDigest = prevRetirementDigest,
                )
            } finally {
                nonce.fill(0)
                defBytes.fill(0)
            }
            val record = NativeDevicePairingRecordV1(body, LocalDevicePairingPhase.PREPARED)
            val nextState = previous?.next(record) ?: NativeDevicePairingStateV1(0L, listOf(record))
            writeStateLocked(previous, nextState)
            LocalCompanyAuthorityResult.Value(LocalDevicePairingAction(this, record))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: SelfOwnedFailureV1) {
            LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, failure.reason)
        } catch (_: Throwable) {
            LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.STATE_UNCERTAIN,
            )
        }
    }

    public fun proveTarget(
        action: LocalDevicePairingAction,
        possession: LocalDevicePairingPossession,
    ): LocalCompanyAuthorityResult<LocalDevicePairingAction> = lock.withCeremonyLock {
        if (action.owner !== this) {
            return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.ORIGINAL_TARGET_OWNER_REQUIRED,
            )
        }
        try {
            val state = readStateLocked()
                ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                )
            val record = state.records.singleOrNull { it.body.originalActionId == action.originalActionId }
                ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                )
            if (record.phase != LocalDevicePairingPhase.PREPARED) {
                return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                    SelfOwnedInstallationFailureV1.CONFLICT,
                )
            }
            val challenge = LocalDevicePairingChallenge.fromNative(record.body)
            val target = record.body.requested().target
            val targetPub = target.copyPublicPoint()
            val message = NativeDevicePairingWireV1.possessionMessage(challenge)
            val sig = possession.copySignature()
            val verified = try {
                IosSelfOwnedSigningKey.verifyP256LowSP1363(targetPub, message, sig)
            } finally {
                targetPub.fill(0)
                message.fill(0)
                sig.fill(0)
            }
            if (!verified) {
                return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                    SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED,
                )
            }
            val proofBytes = possession.copyWireBytes()
            val nextRecord = try {
                record.copy(
                    phase = LocalDevicePairingPhase.TARGET_PROVED,
                    possession = SelfOwnedOctetsV1(proofBytes, LocalDevicePairingProfileV1.MAXIMUM_POSSESSION_BYTES),
                )
            } finally {
                proofBytes.fill(0)
            }
            val nextState = state.next(nextRecord)
            writeStateLocked(state, nextState)
            LocalCompanyAuthorityResult.Value(LocalDevicePairingAction(this, nextRecord))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.INVALID_INPUT,
            )
        }
    }

    public fun approve(
        action: LocalDevicePairingAction,
        headLogin: String,
        headSecret: CharArray,
    ): LocalCompanyAuthorityResult<LocalDevicePairingApproval> {
        val ownSecret = headSecret.copyOf()
        headSecret.fill('\u0000')
        try {
            return lock.withCeremonyLock {
                if (action.owner !== this) {
                    return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.ORIGINAL_TARGET_OWNER_REQUIRED,
                    )
                }
                if (!custody.isNewCeremoniesAllowed()) {
                    return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                        SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN,
                    )
                }
                val initialState = readStateLocked()
                    ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                    )
                val initialRecord = initialState.records.singleOrNull { it.body.originalActionId == action.originalActionId }
                    ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                    )
                if (initialRecord.phase !in setOf(
                        LocalDevicePairingPhase.TARGET_PROVED,
                        LocalDevicePairingPhase.HEAD_CONSENT_INTENT,
                    )
                ) {
                    return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                        SelfOwnedInstallationFailureV1.CONFLICT,
                    )
                }
                val preparedHead = initialRecord.body.preparedHead
                val elapsed = boot.elapsedMillis()
                if (preparedHead.observation.moment.bootId != bootId || elapsed >= preparedHead.deadlineElapsedMillis) {
                    return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                        SelfOwnedInstallationFailureV1.CONFLICT,
                    )
                }
                val now = maxOf(elapsed, preparedHead.observation.moment.elapsedMillis)
                val actionMsg = NativeDevicePairingWireV1.actionMessage(initialRecord)
                val actionDigest = try { sha256(actionMsg) } finally { actionMsg.fill(0) }

                // Verify head credentials with durable throttling FIRST before mutating ledger state,
                // and allow clean retry if the record was already in HEAD_CONSENT_INTENT.
                when (val auth = custody.verifyHeadCredentialsForCeremony(headLogin, ownSecret, boot)) {
                    is LocalCompanyAuthorityResult.Value -> Unit
                    is LocalCompanyAuthorityResult.Unavailable -> return@withCeremonyLock auth
                }

                val consentRecord: NativeDevicePairingRecordV1
                val consentState: NativeDevicePairingStateV1
                val consent: NativeDevicePairingConsentV1
                if (initialRecord.phase == LocalDevicePairingPhase.TARGET_PROVED) {
                    val forbidden = buildSet {
                        addAll(initialRecord.body.origin.reservedOriginalIds())
                        initialState.records.forEach { addAll(it.nativeIds()) }
                    }
                    var consentId = DomainId.random()
                    while (consentId in forbidden) consentId = DomainId.random()
                    consent = NativeDevicePairingConsentV1(
                        consentId = consentId,
                        actionDigest = actionDigest,
                        observation = LocalAuthenticationObservation(issuerContextId, MonotonicMoment(bootId, now)),
                        accountRevision = preparedHead.accountRevision,
                        credentialRevision = preparedHead.credentialRevision,
                        retainedRevision = initialState.generation,
                        osBootCount = preparedHead.osBootCount,
                        deadlineElapsedMillis = preparedHead.deadlineElapsedMillis,
                    )
                    consentRecord = initialRecord.copy(
                        phase = LocalDevicePairingPhase.HEAD_CONSENT_INTENT,
                        consent = consent,
                    )
                    consentState = initialState.next(consentRecord)
                    writeStateLocked(initialState, consentState)
                } else {
                    val existingConsent = initialRecord.consent
                    if (existingConsent == null || existingConsent.actionDigest != actionDigest ||
                        existingConsent.observation.moment.bootId != bootId
                    ) {
                        return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                            LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                            SelfOwnedInstallationFailureV1.CONFLICT,
                        )
                    }
                    consent = existingConsent
                    consentRecord = initialRecord
                    consentState = initialState
                }

                val approvedHead = NativeDevicePairingApprovedHeadV1(
                    accountRevision = consent.accountRevision,
                    credentialRevision = consent.credentialRevision,
                    retainedRevision = consentState.generation,
                    osBootCount = consent.osBootCount,
                    deadlineElapsedMillis = consent.deadlineElapsedMillis,
                )
                val signingRecord = consentRecord.copy(
                    phase = LocalDevicePairingPhase.SIGNING_INTENT,
                    approvedHead = approvedHead,
                )
                // Write-ahead SIGNING_INTENT durably BEFORE invoking Company Root signing.
                val signingState = consentState.next(signingRecord)
                writeStateLocked(consentState, signingState)
                val endorseMsg = NativeDevicePairingWireV1.endorsementMessage(signingRecord)
                val sigResult = try {
                    custody.signRootCanonical(endorseMsg)
                } finally {
                    endorseMsg.fill(0)
                }
                val sigBytes = when (sigResult) {
                    is LocalCompanyAuthorityResult.Value -> sigResult.value
                    is LocalCompanyAuthorityResult.Unavailable -> return@withCeremonyLock sigResult
                }
                val approvedRecord = try {
                    signingRecord.copy(
                        phase = LocalDevicePairingPhase.APPROVED,
                        rootEndorsement = SelfOwnedOctetsV1(sigBytes, 64),
                    )
                } finally {
                    sigBytes.fill(0)
                }
                val approvedState = signingState.next(approvedRecord)
                writeStateLocked(signingState, approvedState)
                LocalCompanyAuthorityResult.Value(LocalDevicePairingApproval(approvedRecord, rootAnnouncementDoc()))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            return LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.STATE_UNCERTAIN,
            )
        } finally {
            ownSecret.fill('\u0000')
        }
    }

    public fun review(originalActionId: DomainId): LocalCompanyAuthorityResult<LocalDevicePairingAction> =
        lock.withCeremonyLock {
            val state = readStateLocked()
                ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                )
            val record = state.records.singleOrNull { it.body.originalActionId == originalActionId }
                ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                )
            LocalCompanyAuthorityResult.Value(LocalDevicePairingAction(this, record))
        }

    public fun recoverApproval(originalActionId: DomainId): LocalCompanyAuthorityResult<LocalDevicePairingApproval> =
        lock.withCeremonyLock {
            val state = readStateLocked()
                ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                )
            val record = state.records.singleOrNull { it.body.originalActionId == originalActionId }
                ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                )
            if (record.phase != LocalDevicePairingPhase.APPROVED) {
                return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                )
            }
            LocalCompanyAuthorityResult.Value(LocalDevicePairingApproval(record, rootAnnouncementDoc()))
        }

    public fun retained(): LocalCompanyAuthorityResult<List<LocalDevicePairingReference>> =
        lock.withCeremonyLock {
            val state = readStateLocked() ?: return@withCeremonyLock LocalCompanyAuthorityResult.Value(emptyList())
            LocalCompanyAuthorityResult.Value(state.records.map { it.reference() })
        }

    public fun retireKnownUnsigned(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalDevicePairingUnsignedRetirement> = lock.withCeremonyLock {
        try {
            val state = readStateLocked()
                ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                )
            val record = state.records.singleOrNull { it.body.originalActionId == originalActionId }
                ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                )
            if (record.phase == LocalDevicePairingPhase.RETIRED_KNOWN_UNSIGNED) {
                return@withCeremonyLock LocalCompanyAuthorityResult.Value(
                    LocalDevicePairingUnsignedRetirement.fromNative(record, rootAnnouncementDoc()),
                )
            }
            if (record.phase !in setOf(
                    LocalDevicePairingPhase.PREPARED,
                    LocalDevicePairingPhase.TARGET_PROVED,
                    LocalDevicePairingPhase.HEAD_CONSENT_INTENT,
                )
            ) {
                return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                    SelfOwnedInstallationFailureV1.CONFLICT,
                )
            }
            val forbidden = buildSet {
                addAll(record.body.origin.reservedOriginalIds())
                state.records.forEach { addAll(it.nativeIds()) }
            }
            var dispositionId = DomainId.random()
            while (dispositionId in forbidden) dispositionId = DomainId.random()
            val unsignedDigest = NativeDevicePairingWireV1.unsignedRecordDigest(
                record.body,
                record.phase,
                record.possession,
                record.consent,
            )
            val now = boot.elapsedMillis()
            val disposition = NativeDevicePairingUnsignedDispositionV1(
                dispositionId = dispositionId,
                originalPhase = record.phase,
                originalUnsignedDigest = unsignedDigest,
                retainedRevision = state.generation,
                accountRevision = record.body.preparedHead.accountRevision,
                credentialRevision = record.body.preparedHead.credentialRevision,
                osBootCount = record.body.preparedHead.osBootCount,
                observation = LocalAuthenticationObservation(issuerContextId, MonotonicMoment(bootId, now)),
            )
            val intentRecord = record.copy(
                phase = LocalDevicePairingPhase.UNSIGNED_RETIREMENT_SIGNING_INTENT,
                unsignedDisposition = disposition,
            )
            val intentState = state.next(intentRecord)
            writeStateLocked(state, intentState)

            val retireMsg = NativeDevicePairingWireV1.retirementMessage(intentRecord)
            val sigResult = try {
                custody.signRootCanonical(retireMsg)
            } finally {
                retireMsg.fill(0)
            }
            val sigBytes = when (sigResult) {
                is LocalCompanyAuthorityResult.Value -> sigResult.value
                is LocalCompanyAuthorityResult.Unavailable -> return@withCeremonyLock sigResult
            }
            val retiredRecord = try {
                intentRecord.copy(
                    phase = LocalDevicePairingPhase.RETIRED_KNOWN_UNSIGNED,
                    retirementEndorsement = SelfOwnedOctetsV1(sigBytes, 64),
                )
            } finally {
                sigBytes.fill(0)
            }
            val retiredState = intentState.next(retiredRecord)
            writeStateLocked(intentState, retiredState)
            LocalCompanyAuthorityResult.Value(
                LocalDevicePairingUnsignedRetirement.fromNative(retiredRecord, rootAnnouncementDoc()),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.STATE_UNCERTAIN,
            )
        }
    }

    public fun recoverUnsignedRetirement(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalDevicePairingUnsignedRetirement> = lock.withCeremonyLock {
        val state = readStateLocked()
            ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
            )
        val record = state.records.singleOrNull { it.body.originalActionId == originalActionId }
            ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
            )
        if (record.phase != LocalDevicePairingPhase.RETIRED_KNOWN_UNSIGNED) {
            return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
            )
        }
        LocalCompanyAuthorityResult.Value(
            LocalDevicePairingUnsignedRetirement.fromNative(record, rootAnnouncementDoc()),
        )
    }

    public fun markAdmitted(originalActionId: DomainId, requestId: DomainId, deviceId: DomainId, eventId: DomainId) {
        lock.withCeremonyLock {
            val ledger = readAdmissionsLocked()
            val filtered = ledger.entries.filterNot { it.actionId == originalActionId.value }
            writeAdmissionsLocked(
                IosDeviceAdmissionLedgerV1(
                    filtered + IosDeviceAdmissionEntryV1(
                        actionId = originalActionId.value,
                        requestId = requestId.value,
                        deviceId = deviceId.value,
                        admitted = true,
                        eventId = eventId.value,
                    ),
                ),
            )
        }
    }

    public fun findApprovedSdkIdentityForDevice(deviceId: DomainId): LocalDevicePairingSdkIdentityV2? =
        lock.withCeremonyLock {
            val state = readStateLocked() ?: return@withCeremonyLock null
            state.records.lastOrNull {
                it.phase == LocalDevicePairingPhase.APPROVED &&
                    it.body.requested().admission.deviceId == deviceId &&
                    it.body.requested().sdkIdentity != null
            }?.body?.requested()?.sdkIdentity
        }

    public fun findApprovedSdkIdentityByPeer(
        exactAppId: AppId,
        peerId: PeerId,
        fingerprint: PeerFingerprint,
    ): Pair<LocalDeviceAdmission, LocalDevicePairingSdkIdentityV2>? = lock.withCeremonyLock {
        val state = readStateLocked() ?: return@withCeremonyLock null
        val match = state.records.lastOrNull { record ->
            if (record.phase != LocalDevicePairingPhase.APPROVED) return@lastOrNull false
            val sdk = record.body.requested().sdkIdentity ?: return@lastOrNull false
            sdk.appId == exactAppId && sdk.peerId == peerId && sdk.fingerprint == fingerprint
        } ?: return@withCeremonyLock null
        val req = match.body.requested()
        req.admission to checkNotNull(req.sdkIdentity)
    }

    public fun findApprovedOriginForDevice(deviceId: DomainId): LocalDeviceReadmissionOriginV1? =
        lock.withCeremonyLock {
            val state = readStateLocked() ?: return@withCeremonyLock null
            val record = state.records.lastOrNull {
                it.phase == LocalDevicePairingPhase.APPROVED &&
                    it.body.requested().admission.deviceId == deviceId
            } ?: return@withCeremonyLock null
            val requested = record.body.requested()
            val sdk = requested.sdkIdentity ?: return@withCeremonyLock null
            val master = requested.masterSdkOriginal ?: return@withCeremonyLock null
            val cert = NativeDevicePairingWireV1.certificate(record)
            val digest = try { sha256(cert) } finally { cert.fill(0) }
            LocalDeviceReadmissionOriginV1.capture(
                originalActionId = record.body.originalActionId,
                originalRequestId = requested.request.requestId,
                authorityDigest = digest,
                admission = requested.admission,
                sdkIdentity = sdk,
                masterSdkOriginal = master,
            )
        }

    public fun isRecordedAdmitted(originalActionId: DomainId): DomainId? = lock.withCeremonyLock {
        readAdmissionsLocked().entries
            .singleOrNull { it.actionId == originalActionId.value && it.admitted }
            ?.eventId?.let(::DomainId)
    }

    private companion object {
        const val LEDGER_FILE = "ios-master-device-pairings-v1.enc"
        const val ADMISSION_FILE = "ios-master-device-admissions-v1.enc"
        const val MAX_PLAINTEXT_BYTES = LocalDevicePairingProfileV1.MAXIMUM_PLAINTEXT_BYTES
        const val MAX_SEALED_BYTES = MAX_PLAINTEXT_BYTES + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES
        const val CEREMONY_DEADLINE_MILLIS = 3_600_000L
    }
}

@Serializable
private data class IosEmployeeEnrollmentStatusEntryV1(
    val actionId: String,
    val requestId: String,
    val actorId: String,
    val phase: String,
    val eventId: String? = null,
    val journalStarted: Boolean = false,
)

@Serializable
private data class IosEmployeeEnrollmentStatusLedgerV1(
    val entries: List<IosEmployeeEnrollmentStatusEntryV1> = emptyList(),
)

/** Metadata for a consumed iOS Master employee enrollment needed to open its cohost intent journal. */
public data class IosEnrolledEmployeeJournalMeta(
    public val originalActionId: DomainId,
    public val originalRequestId: DomainId,
    public val actorId: DomainId,
    public val intentJournalId: DomainId,
    public val intentJournalKeyId: DomainId,
    public val journalEnrollmentStarted: Boolean,
)

/**
 * Genuine Keychain-sealed iOS Master employee-enrollment ledger (Option 2 / 5-platform parity).
 */
@OptIn(ExperimentalForeignApi::class)
public class IosMasterEmployeeEnrollmentCustody(
    private val custody: IosOriginalTargetCustody,
    private val boot: IosOriginalBootSession,
    private val bootId: DomainId,
    private val issuerContextId: DomainId,
) {
    private val lock = NSRecursiveLock()
    private val ledgerScope: String =
        "cred-" + sha256("ukkera.ios.master.employee-enrollment-ledger/v1|${custody.coordinates.installationId.value}".encodeToByteArray()).value.take(32)
    private val ledgerAad =
        "ukkera.ios.master.employee-enrollment-ledger/v1|${custody.composition.directoryLabel}|${custody.coordinates.installationId.value}".encodeToByteArray()
    private val statusAad =
        "ukkera.ios.master.employee-enrollment-status/v1|${custody.composition.directoryLabel}|${custody.coordinates.installationId.value}".encodeToByteArray()

    private fun readStateLocked(): NativeEmployeeEnrollmentStateV1? {
        custody.assertContinuity()
        val sealed = custody.lease.readJournalFile(ledgerScope, LEDGER_FILE, MAX_SEALED_BYTES) ?: return null
        val plain = custody.storageKey.openJournal(sealed, ledgerAad, MAX_PLAINTEXT_BYTES)
        return try {
            NativeEmployeeEnrollmentWireV1.decode(plain)
        } finally {
            plain.fill(0)
        }
    }

    private fun writeStateLocked(previous: NativeEmployeeEnrollmentStateV1?, next: NativeEmployeeEnrollmentStateV1) {
        custody.assertContinuity()
        NativeEmployeeEnrollmentWireV1.validateTransition(previous, next)
        val plain = NativeEmployeeEnrollmentWireV1.encodeWithCompletionCapacity(next)
        try {
            val sealed = custody.storageKey.sealJournal(plain, ledgerAad, MAX_PLAINTEXT_BYTES)
            custody.lease.replaceJournalFileAtomic(ledgerScope, LEDGER_FILE, sealed, MAX_SEALED_BYTES)
        } finally {
            plain.fill(0)
        }
    }

    private fun readStatusLocked(): IosEmployeeEnrollmentStatusLedgerV1 {
        custody.assertContinuity()
        val sealed = custody.lease.readFile(STATUS_FILE, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
            ?: return IosEmployeeEnrollmentStatusLedgerV1()
        val plain = custody.storageKey.open(sealed, statusAad)
        return try {
            iosCeremonyJson.decodeFromString<IosEmployeeEnrollmentStatusLedgerV1>(plain.decodeToString())
        } finally {
            plain.fill(0)
        }
    }

    private fun writeStatusLocked(ledger: IosEmployeeEnrollmentStatusLedgerV1) {
        custody.assertContinuity()
        val plain = iosCeremonyJson.encodeToString(ledger).encodeToByteArray()
        try {
            val sealed = custody.storageKey.seal(plain, statusAad)
            custody.lease.replaceFileAtomic(STATUS_FILE, sealed, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
        } finally {
            plain.fill(0)
        }
    }

    private fun effectivePhaseLocked(
        record: NativeEmployeeEnrollmentRecordV1,
        status: IosEmployeeEnrollmentStatusLedgerV1,
    ): LocalEmployeeEnrollmentPhase {
        val entry = status.entries.singleOrNull { it.actionId == record.originalActionId.value } ?: return record.phase
        return runCatching { LocalEmployeeEnrollmentPhase.valueOf(entry.phase) }
            .getOrElse { selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE) }
    }

    public fun prepare(
        requested: LocalEmployeeEnrollmentDefinition,
        anchor: IosMasterCeremonyAnchor,
    ): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAction> = lock.withCeremonyLock {
        if (!custody.isNewCeremoniesAllowed()) {
            return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN,
            )
        }
        try {
            val previous = readStateLocked()
            val alloc = custody.allocationCommitment
            val human = custody.humanReference
            val target = NativeEmployeeEnrollmentTargetV1(
                coordinates = custody.coordinates,
                allocationDigest = alloc.digest,
                bindingDigest = alloc.originalNativeBindingDigest,
                installationRequestId = anchor.installationRequestId,
                installationDefinitionDigest = anchor.installationDefinitionDigest,
                installationReceiptDigest = anchor.installationReceiptDigest,
                authorityEpoch = anchor.authorityEpoch,
                preparationParent = anchor.recordedHead(),
                preparationAnchorDigest = anchor.historyDigest,
                rootId = human.rootId,
                rootKeyId = human.rootKeyId,
                rootDocumentDigest = human.rootDocumentDigest,
                foundingActionId = human.foundingActionId,
                headAuthorityId = human.headAuthorityId,
                headEnrollmentId = human.headEnrollmentId,
                rootFingerprint = custody.rootFingerprint,
            )
            val forbidden = mutableSetOf<DomainId>().apply {
                addAll(target.reservedOriginalIds())
                add(requested.request.requestId)
                add(requested.request.targetId)
                previous?.records?.forEach { addAll(it.nativeIds()) }
            }
            fun freshId(): DomainId {
                var id = DomainId.random()
                while (!forbidden.add(id)) id = DomainId.random()
                return id
            }
            val actionId = freshId()
            val clientAllocId = freshId()
            val intentJournalId = freshId()
            val intentJournalKeyId = freshId()
            val now = boot.elapsedMillis()
            val company = custody.companyAuthorityView
            val preparedHead = NativeEmployeeEnrollmentHeadV1(
                companyName = company.companyName,
                headName = company.headName,
                headLogin = company.headLogin,
                accountRevision = company.headAccountRevision.value,
                credentialRevision = company.headCredentialRevision.value,
                retainedRevision = previous?.generation ?: 0L,
                osBootCount = 1,
                observation = LocalAuthenticationObservation(issuerContextId, MonotonicMoment(bootId, now)),
                deadlineElapsedMillis = now + CEREMONY_DEADLINE_MILLIS,
            )
            val defBytes = requested.copyWireBytes()
            val record = try {
                NativeEmployeeEnrollmentRecordV1(
                    originalActionId = actionId,
                    clientAllocationId = clientAllocId,
                    intentJournalId = intentJournalId,
                    intentJournalKeyId = intentJournalKeyId,
                    target = target,
                    definition = SelfOwnedOctetsV1(defBytes, LocalEmployeeEnrollmentProfileV1.MAXIMUM_DEFINITION_BYTES),
                    preparedHead = preparedHead,
                    phase = LocalEmployeeEnrollmentPhase.PREPARED,
                )
            } finally {
                defBytes.fill(0)
            }
            val nextState = previous?.next(record) ?: NativeEmployeeEnrollmentStateV1(0L, listOf(record))
            writeStateLocked(previous, nextState)
            LocalCompanyAuthorityResult.Value(
                LocalEmployeeEnrollmentAction(
                    owner = this,
                    originalActionId = actionId,
                    requested = requested,
                    companyName = company.companyName,
                    headName = company.headName,
                    headLogin = company.headLogin,
                    rootFingerprint = custody.rootFingerprint,
                ),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: SelfOwnedFailureV1) {
            LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, failure.reason)
        } catch (_: Throwable) {
            LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.STATE_UNCERTAIN,
            )
        }
    }

    public fun approve(
        action: LocalEmployeeEnrollmentAction,
        headLogin: String,
        headSecret: CharArray,
    ): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAuthorityReceipt> {
        val ownSecret = headSecret.copyOf()
        headSecret.fill('\u0000')
        try {
            return lock.withCeremonyLock {
                if (action.owner !== this) {
                    return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.ORIGINAL_TARGET_OWNER_REQUIRED,
                    )
                }
                if (!custody.isNewCeremoniesAllowed()) {
                    return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                        SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN,
                    )
                }
                val state = readStateLocked()
                    ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                    )
                val record = state.records.singleOrNull { it.originalActionId == action.originalActionId }
                    ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                    )
                if (record.phase != LocalEmployeeEnrollmentPhase.PREPARED) {
                    return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                        SelfOwnedInstallationFailureV1.CONFLICT,
                    )
                }
                val preparedHead = record.preparedHead
                if (preparedHead.observation.moment.bootId != bootId || boot.elapsedMillis() >= preparedHead.deadlineElapsedMillis) {
                    return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                        SelfOwnedInstallationFailureV1.CONFLICT,
                    )
                }
                when (val auth = custody.verifyHeadCredentialsForCeremony(headLogin, ownSecret, boot)) {
                    is LocalCompanyAuthorityResult.Value -> Unit
                    is LocalCompanyAuthorityResult.Unavailable -> return@withCeremonyLock auth
                }
                val approval = NativeEmployeeEnrollmentApprovalV1(
                    accountRevision = preparedHead.accountRevision,
                    credentialRevision = preparedHead.credentialRevision,
                    retainedRevision = state.generation,
                    osBootCount = preparedHead.osBootCount,
                    deadlineElapsedMillis = preparedHead.deadlineElapsedMillis,
                )
                val signingRecord = record.copy(
                    phase = LocalEmployeeEnrollmentPhase.SIGNING_INTENT,
                    approvedHead = approval,
                )
                // Persist write-ahead SIGNING_INTENT durably BEFORE invoking Company Root signing.
                val signingState = state.next(signingRecord)
                writeStateLocked(state, signingState)
                val endorseMsg = NativeEmployeeEnrollmentWireV1.endorsementMessage(signingRecord)
                val sigResult = try {
                    custody.signRootCanonical(endorseMsg)
                } finally {
                    endorseMsg.fill(0)
                }
                val sigBytes = when (sigResult) {
                    is LocalCompanyAuthorityResult.Value -> sigResult.value
                    is LocalCompanyAuthorityResult.Unavailable -> return@withCeremonyLock sigResult
                }
                val approvedRecord = try {
                    signingRecord.copy(
                        phase = LocalEmployeeEnrollmentPhase.APPROVED,
                        rootEndorsement = SelfOwnedOctetsV1(sigBytes, 64),
                    )
                } finally {
                    sigBytes.fill(0)
                }
                val approvedState = signingState.next(approvedRecord)
                writeStateLocked(signingState, approvedState)
                LocalCompanyAuthorityResult.Value(LocalEmployeeEnrollmentAuthorityReceipt(approvedRecord))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            return LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.STATE_UNCERTAIN,
            )
        } finally {
            ownSecret.fill('\u0000')
        }
    }

    public fun review(originalActionId: DomainId): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAction> =
        lock.withCeremonyLock {
            val state = readStateLocked()
                ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                )
            val record = state.records.singleOrNull { it.originalActionId == originalActionId }
                ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                )
            LocalCompanyAuthorityResult.Value(
                LocalEmployeeEnrollmentAction(
                    owner = this,
                    originalActionId = record.originalActionId,
                    requested = record.requested(),
                    companyName = record.preparedHead.companyName,
                    headName = record.preparedHead.headName,
                    headLogin = record.preparedHead.headLogin,
                    rootFingerprint = record.target.rootFingerprint,
                ),
            )
        }

    public fun recoverApproval(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAuthorityReceipt> = lock.withCeremonyLock {
        try {
            val state = readStateLocked()
                ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                )
            val record = state.records.singleOrNull { it.originalActionId == originalActionId }
                ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                )
            val status = readStatusLocked()
            if (effectivePhaseLocked(record, status) != LocalEmployeeEnrollmentPhase.APPROVED) {
                return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                )
            }
            LocalCompanyAuthorityResult.Value(LocalEmployeeEnrollmentAuthorityReceipt(record))
        } catch (failure: SelfOwnedFailureV1) {
            LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, failure.reason)
        }
    }

    public fun recoverConnection(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAuthorityReceipt> = lock.withCeremonyLock {
        val state = readStateLocked()
            ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
            )
        val record = state.records.singleOrNull { it.originalActionId == originalActionId }
            ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
            )
        if (record.rootEndorsement.size != 64) {
            return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
            )
        }
        LocalCompanyAuthorityResult.Value(LocalEmployeeEnrollmentAuthorityReceipt(record))
    }

    public fun retained(): LocalCompanyAuthorityResult<List<LocalEmployeeEnrollmentReference>> =
        lock.withCeremonyLock {
            try {
                val state = readStateLocked() ?: return@withCeremonyLock LocalCompanyAuthorityResult.Value(emptyList())
                val status = readStatusLocked()
                LocalCompanyAuthorityResult.Value(
                    state.records.map { rec ->
                        val req = rec.requested().request
                        LocalEmployeeEnrollmentReference(
                            originalActionId = rec.originalActionId,
                            originalRequestId = req.requestId,
                            actorId = req.targetId,
                            phase = effectivePhaseLocked(rec, status),
                        )
                    },
                )
            } catch (failure: SelfOwnedFailureV1) {
                LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, failure.reason)
            }
        }

    public fun findApprovedByRequestId(originalRequestId: DomainId): LocalEmployeeEnrollmentAuthorityReceipt? =
        lock.withCeremonyLock {
            val state = readStateLocked() ?: return@withCeremonyLock null
            val status = readStatusLocked()
            val rec = state.records.singleOrNull { it.requested().request.requestId == originalRequestId }
                ?: return@withCeremonyLock null
            if (effectivePhaseLocked(rec, status) != LocalEmployeeEnrollmentPhase.APPROVED) return@withCeremonyLock null
            LocalEmployeeEnrollmentAuthorityReceipt(rec)
        }

    public fun findAnyByRequestId(
        originalRequestId: DomainId,
    ): Pair<LocalEmployeeEnrollmentAuthorityReceipt, LocalEmployeeEnrollmentPhase>? = lock.withCeremonyLock {
        val state = readStateLocked() ?: return@withCeremonyLock null
        val status = readStatusLocked()
        val rec = state.records.singleOrNull { it.requested().request.requestId == originalRequestId }
            ?: return@withCeremonyLock null
        if (rec.rootEndorsement.size != 64) return@withCeremonyLock null
        LocalEmployeeEnrollmentAuthorityReceipt(rec) to effectivePhaseLocked(rec, status)
    }

    public fun markConsumed(originalActionId: DomainId, originalRequestId: DomainId, actorId: DomainId, eventId: DomainId) {
        lock.withCeremonyLock {
            val status = readStatusLocked()
            val existing = status.entries.singleOrNull { it.actionId == originalActionId.value }
            val filtered = status.entries.filterNot { it.actionId == originalActionId.value }
            writeStatusLocked(
                IosEmployeeEnrollmentStatusLedgerV1(
                    filtered + IosEmployeeEnrollmentStatusEntryV1(
                        actionId = originalActionId.value,
                        requestId = originalRequestId.value,
                        actorId = actorId.value,
                        phase = LocalEmployeeEnrollmentPhase.CONSUMED.name,
                        eventId = eventId.value,
                        journalStarted = existing?.journalStarted ?: false,
                    ),
                ),
            )
        }
    }

    public fun markRejected(originalActionId: DomainId, originalRequestId: DomainId, actorId: DomainId) {
        lock.withCeremonyLock {
            val status = readStatusLocked()
            val filtered = status.entries.filterNot { it.actionId == originalActionId.value }
            writeStatusLocked(
                IosEmployeeEnrollmentStatusLedgerV1(
                    filtered + IosEmployeeEnrollmentStatusEntryV1(
                        actionId = originalActionId.value,
                        requestId = originalRequestId.value,
                        actorId = actorId.value,
                        phase = LocalEmployeeEnrollmentPhase.REJECTED.name,
                    ),
                ),
            )
        }
    }

    public fun journalMetaForConsumedRequest(originalRequestId: DomainId): IosEnrolledEmployeeJournalMeta? =
        lock.withCeremonyLock {
            val state = readStateLocked() ?: return@withCeremonyLock null
            val status = readStatusLocked()
            val rec = state.records.singleOrNull { it.requested().request.requestId == originalRequestId }
                ?: return@withCeremonyLock null
            val entry = status.entries.singleOrNull {
                it.actionId == rec.originalActionId.value && it.phase == LocalEmployeeEnrollmentPhase.CONSUMED.name
            } ?: return@withCeremonyLock null
            IosEnrolledEmployeeJournalMeta(
                originalActionId = rec.originalActionId,
                originalRequestId = originalRequestId,
                actorId = rec.requested().request.targetId,
                intentJournalId = rec.intentJournalId,
                intentJournalKeyId = rec.intentJournalKeyId,
                journalEnrollmentStarted = entry.journalStarted,
            )
        }

    public fun markJournalEnrollmentStarted(originalRequestId: DomainId): Boolean = lock.withCeremonyLock {
        val status = readStatusLocked()
        val entry = status.entries.singleOrNull {
            it.requestId == originalRequestId.value && it.phase == LocalEmployeeEnrollmentPhase.CONSUMED.name
        } ?: return@withCeremonyLock false
        if (entry.journalStarted) return@withCeremonyLock true
        val updated = status.entries.map {
            if (it.actionId == entry.actionId) it.copy(journalStarted = true) else it
        }
        writeStatusLocked(IosEmployeeEnrollmentStatusLedgerV1(updated))
        true
    }

    private companion object {
        const val LEDGER_FILE = "ios-master-employee-enrollments-v1.enc"
        const val STATUS_FILE = "ios-master-employee-enrollment-status-v1.enc"
        const val MAX_PLAINTEXT_BYTES = LocalEmployeeEnrollmentProfileV1.MAXIMUM_PLAINTEXT_BYTES
        const val MAX_SEALED_BYTES = MAX_PLAINTEXT_BYTES + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES
        const val CEREMONY_DEADLINE_MILLIS = 3_600_000L
    }
}

@Serializable
private data class IosEmployeePolicyStatusEntryV1(
    val actionId: String,
    val requestId: String,
    val actorId: String,
    val phase: String,
    val eventId: String? = null,
)

@Serializable
private data class IosEmployeePolicyStatusLedgerV1(
    val entries: List<IosEmployeePolicyStatusEntryV1> = emptyList(),
)

/**
 * Genuine Keychain-sealed iOS Master employee-policy activation ledger (Option 2 / 5-platform parity).
 */
@OptIn(ExperimentalForeignApi::class)
public class IosMasterEmployeePolicyCustody(
    private val custody: IosOriginalTargetCustody,
    private val boot: IosOriginalBootSession,
    private val bootId: DomainId,
    private val issuerContextId: DomainId,
) {
    private val lock = NSRecursiveLock()
    private val ledgerScope: String =
        "cred-" + sha256("ukkera.ios.master.employee-policy-ledger/v1|${custody.coordinates.installationId.value}".encodeToByteArray()).value.take(32)
    private val ledgerAad =
        "ukkera.ios.master.employee-policy-ledger/v1|${custody.composition.directoryLabel}|${custody.coordinates.installationId.value}".encodeToByteArray()
    private val statusAad =
        "ukkera.ios.master.employee-policy-status/v1|${custody.composition.directoryLabel}|${custody.coordinates.installationId.value}".encodeToByteArray()

    private fun readStateLocked(): NativeEmployeePolicyActivationStateV1? {
        custody.assertContinuity()
        val sealed = custody.lease.readJournalFile(ledgerScope, LEDGER_FILE, MAX_SEALED_BYTES) ?: return null
        val plain = custody.storageKey.openJournal(sealed, ledgerAad, MAX_PLAINTEXT_BYTES)
        return try {
            NativeEmployeePolicyActivationWireV1.decode(plain)
        } finally {
            plain.fill(0)
        }
    }

    private fun writeStateLocked(
        previous: NativeEmployeePolicyActivationStateV1?,
        next: NativeEmployeePolicyActivationStateV1,
    ) {
        custody.assertContinuity()
        NativeEmployeePolicyActivationWireV1.validateTransition(previous, next)
        val plain = NativeEmployeePolicyActivationWireV1.encodeWithCompletionCapacity(next)
        try {
            val sealed = custody.storageKey.sealJournal(plain, ledgerAad, MAX_PLAINTEXT_BYTES)
            custody.lease.replaceJournalFileAtomic(ledgerScope, LEDGER_FILE, sealed, MAX_SEALED_BYTES)
        } finally {
            plain.fill(0)
        }
    }

    private fun readStatusLocked(): IosEmployeePolicyStatusLedgerV1 {
        custody.assertContinuity()
        val sealed = custody.lease.readFile(STATUS_FILE, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
            ?: return IosEmployeePolicyStatusLedgerV1()
        val plain = custody.storageKey.open(sealed, statusAad)
        return try {
            iosCeremonyJson.decodeFromString<IosEmployeePolicyStatusLedgerV1>(plain.decodeToString())
        } finally {
            plain.fill(0)
        }
    }

    private fun writeStatusLocked(ledger: IosEmployeePolicyStatusLedgerV1) {
        custody.assertContinuity()
        val plain = iosCeremonyJson.encodeToString(ledger).encodeToByteArray()
        try {
            val sealed = custody.storageKey.seal(plain, statusAad)
            custody.lease.replaceFileAtomic(STATUS_FILE, sealed, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
        } finally {
            plain.fill(0)
        }
    }

    private fun effectivePhaseLocked(
        record: NativeEmployeePolicyActivationRecordV1,
        status: IosEmployeePolicyStatusLedgerV1,
    ): LocalEmployeePolicyActivationPhase {
        val entry = status.entries.singleOrNull { it.actionId == record.originalActionId.value } ?: return record.phase
        return runCatching { LocalEmployeePolicyActivationPhase.valueOf(entry.phase) }
            .getOrElse { selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE) }
    }

    public fun prepare(
        requested: LocalEmployeePolicyActivationDefinition,
        anchor: IosMasterCeremonyAnchor,
    ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAction> = lock.withCeremonyLock {
        if (!custody.isNewCeremoniesAllowed()) {
            return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN,
            )
        }
        try {
            val previous = readStateLocked()
            val alloc = custody.allocationCommitment
            val human = custody.humanReference
            val target = NativeEmployeePolicyActivationTargetV1(
                coordinates = custody.coordinates,
                allocationDigest = alloc.digest,
                bindingDigest = alloc.originalNativeBindingDigest,
                installationRequestId = anchor.installationRequestId,
                installationDefinitionDigest = anchor.installationDefinitionDigest,
                installationReceiptDigest = anchor.installationReceiptDigest,
                authorityEpoch = anchor.authorityEpoch,
                preparationParent = anchor.recordedHead(),
                preparationAnchorDigest = anchor.historyDigest,
                rootId = human.rootId,
                rootKeyId = human.rootKeyId,
                rootDocumentDigest = human.rootDocumentDigest,
                foundingActionId = human.foundingActionId,
                headAuthorityId = human.headAuthorityId,
                headEnrollmentId = human.headEnrollmentId,
                rootFingerprint = custody.rootFingerprint,
            )
            val forbidden = mutableSetOf<DomainId>().apply {
                addAll(target.reservedOriginalIds())
                add(requested.request.requestId)
                previous?.records?.forEach { addAll(it.nativeIds()) }
            }
            var actionId = DomainId.random()
            while (!forbidden.add(actionId)) actionId = DomainId.random()
            val now = boot.elapsedMillis()
            val company = custody.companyAuthorityView
            val preparedHead = NativeEmployeePolicyActivationHeadV1(
                companyName = company.companyName,
                headName = company.headName,
                headLogin = company.headLogin,
                accountRevision = company.headAccountRevision.value,
                credentialRevision = company.headCredentialRevision.value,
                retainedRevision = previous?.generation ?: 0L,
                osBootCount = 1,
                observation = LocalAuthenticationObservation(issuerContextId, MonotonicMoment(bootId, now)),
                deadlineElapsedMillis = now + CEREMONY_DEADLINE_MILLIS,
            )
            val defBytes = requested.copyWireBytes()
            val record = try {
                NativeEmployeePolicyActivationRecordV1(
                    originalActionId = actionId,
                    target = target,
                    definition = SelfOwnedOctetsV1(defBytes, LocalEmployeePolicyActivationProfileV1.MAXIMUM_DEFINITION_BYTES),
                    preparedHead = preparedHead,
                    phase = LocalEmployeePolicyActivationPhase.PREPARED,
                )
            } finally {
                defBytes.fill(0)
            }
            val nextState = previous?.next(record) ?: NativeEmployeePolicyActivationStateV1(0L, listOf(record))
            writeStateLocked(previous, nextState)
            LocalCompanyAuthorityResult.Value(
                LocalEmployeePolicyActivationAction(
                    owner = this,
                    originalActionId = actionId,
                    requested = requested,
                    companyName = company.companyName,
                    headName = company.headName,
                    headLogin = company.headLogin,
                    rootFingerprint = custody.rootFingerprint,
                ),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: SelfOwnedFailureV1) {
            LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, failure.reason)
        } catch (_: Throwable) {
            LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.STATE_UNCERTAIN,
            )
        }
    }

    public fun approve(
        action: LocalEmployeePolicyActivationAction,
        headLogin: String,
        headSecret: CharArray,
    ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> {
        val ownSecret = headSecret.copyOf()
        headSecret.fill('\u0000')
        try {
            return lock.withCeremonyLock {
                if (action.owner !== this) {
                    return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.ORIGINAL_TARGET_OWNER_REQUIRED,
                    )
                }
                if (!custody.isNewCeremoniesAllowed()) {
                    return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                        SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN,
                    )
                }
                val state = readStateLocked()
                    ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                    )
                val record = state.records.singleOrNull { it.originalActionId == action.originalActionId }
                    ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                    )
                if (record.phase != LocalEmployeePolicyActivationPhase.PREPARED) {
                    return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                        SelfOwnedInstallationFailureV1.CONFLICT,
                    )
                }
                val preparedHead = record.preparedHead
                if (preparedHead.observation.moment.bootId != bootId || boot.elapsedMillis() >= preparedHead.deadlineElapsedMillis) {
                    return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                        SelfOwnedInstallationFailureV1.CONFLICT,
                    )
                }
                when (val auth = custody.verifyHeadCredentialsForCeremony(headLogin, ownSecret, boot)) {
                    is LocalCompanyAuthorityResult.Value -> Unit
                    is LocalCompanyAuthorityResult.Unavailable -> return@withCeremonyLock auth
                }
                val approval = NativeEmployeePolicyActivationApprovalV1(
                    accountRevision = preparedHead.accountRevision,
                    credentialRevision = preparedHead.credentialRevision,
                    retainedRevision = state.generation,
                    osBootCount = preparedHead.osBootCount,
                    deadlineElapsedMillis = preparedHead.deadlineElapsedMillis,
                )
                val signingRecord = record.copy(
                    phase = LocalEmployeePolicyActivationPhase.SIGNING_INTENT,
                    approvedHead = approval,
                )
                // Persist write-ahead SIGNING_INTENT durably BEFORE invoking Company Root signing.
                val signingState = state.next(signingRecord)
                writeStateLocked(state, signingState)
                val endorseMsg = NativeEmployeePolicyActivationWireV1.endorsementMessage(signingRecord)
                val sigResult = try {
                    custody.signRootCanonical(endorseMsg)
                } finally {
                    endorseMsg.fill(0)
                }
                val sigBytes = when (sigResult) {
                    is LocalCompanyAuthorityResult.Value -> sigResult.value
                    is LocalCompanyAuthorityResult.Unavailable -> return@withCeremonyLock sigResult
                }
                val approvedRecord = try {
                    signingRecord.copy(
                        phase = LocalEmployeePolicyActivationPhase.APPROVED,
                        rootEndorsement = SelfOwnedOctetsV1(sigBytes, 64),
                    )
                } finally {
                    sigBytes.fill(0)
                }
                val approvedState = signingState.next(approvedRecord)
                writeStateLocked(signingState, approvedState)
                LocalCompanyAuthorityResult.Value(LocalEmployeePolicyActivationAuthorityReceipt(approvedRecord))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            return LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.STATE_UNCERTAIN,
            )
        } finally {
            ownSecret.fill('\u0000')
        }
    }

    public fun review(originalActionId: DomainId): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAction> =
        lock.withCeremonyLock {
            val state = readStateLocked()
                ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                )
            val record = state.records.singleOrNull { it.originalActionId == originalActionId }
                ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                )
            LocalCompanyAuthorityResult.Value(
                LocalEmployeePolicyActivationAction(
                    owner = this,
                    originalActionId = record.originalActionId,
                    requested = record.requested(),
                    companyName = record.preparedHead.companyName,
                    headName = record.preparedHead.headName,
                    headLogin = record.preparedHead.headLogin,
                    rootFingerprint = record.target.rootFingerprint,
                ),
            )
        }

    public fun recoverApproval(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> = lock.withCeremonyLock {
        try {
            val state = readStateLocked()
                ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                )
            val record = state.records.singleOrNull { it.originalActionId == originalActionId }
                ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                )
            val status = readStatusLocked()
            if (effectivePhaseLocked(record, status) != LocalEmployeePolicyActivationPhase.APPROVED) {
                return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
                )
            }
            LocalCompanyAuthorityResult.Value(LocalEmployeePolicyActivationAuthorityReceipt(record))
        } catch (failure: SelfOwnedFailureV1) {
            LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, failure.reason)
        }
    }

    public fun recoverConnection(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> = lock.withCeremonyLock {
        val state = readStateLocked()
            ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
            )
        val record = state.records.singleOrNull { it.originalActionId == originalActionId }
            ?: return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
            )
        if (record.rootEndorsement.size != 64) {
            return@withCeremonyLock LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED,
            )
        }
        LocalCompanyAuthorityResult.Value(LocalEmployeePolicyActivationAuthorityReceipt(record))
    }

    public fun retained(): LocalCompanyAuthorityResult<List<LocalEmployeePolicyActivationReference>> =
        lock.withCeremonyLock {
            try {
                val state = readStateLocked() ?: return@withCeremonyLock LocalCompanyAuthorityResult.Value(emptyList())
                val status = readStatusLocked()
                LocalCompanyAuthorityResult.Value(
                    state.records.map { rec ->
                        val req = rec.requested().request
                        LocalEmployeePolicyActivationReference(
                            originalActionId = rec.originalActionId,
                            originalRequestId = req.requestId,
                            actorId = req.targetId,
                            phase = effectivePhaseLocked(rec, status),
                        )
                    },
                )
            } catch (failure: SelfOwnedFailureV1) {
                LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, failure.reason)
            }
        }

    public fun markConsumed(originalActionId: DomainId, originalRequestId: DomainId, actorId: DomainId, eventId: DomainId) {
        lock.withCeremonyLock {
            val status = readStatusLocked()
            val filtered = status.entries.filterNot { it.actionId == originalActionId.value }
            writeStatusLocked(
                IosEmployeePolicyStatusLedgerV1(
                    filtered + IosEmployeePolicyStatusEntryV1(
                        actionId = originalActionId.value,
                        requestId = originalRequestId.value,
                        actorId = actorId.value,
                        phase = LocalEmployeePolicyActivationPhase.CONSUMED.name,
                        eventId = eventId.value,
                    ),
                ),
            )
        }
    }

    public fun markRejected(originalActionId: DomainId, originalRequestId: DomainId, actorId: DomainId) {
        lock.withCeremonyLock {
            val status = readStatusLocked()
            val filtered = status.entries.filterNot { it.actionId == originalActionId.value }
            writeStatusLocked(
                IosEmployeePolicyStatusLedgerV1(
                    filtered + IosEmployeePolicyStatusEntryV1(
                        actionId = originalActionId.value,
                        requestId = originalRequestId.value,
                        actorId = actorId.value,
                        phase = LocalEmployeePolicyActivationPhase.REJECTED.name,
                    ),
                ),
            )
        }
    }

    private companion object {
        const val LEDGER_FILE = "ios-master-employee-policies-v1.enc"
        const val STATUS_FILE = "ios-master-employee-policy-status-v1.enc"
        const val MAX_PLAINTEXT_BYTES = LocalEmployeePolicyActivationProfileV1.MAXIMUM_PLAINTEXT_BYTES
        const val MAX_SEALED_BYTES = MAX_PLAINTEXT_BYTES + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES
        const val CEREMONY_DEADLINE_MILLIS = 3_600_000L
    }
}
