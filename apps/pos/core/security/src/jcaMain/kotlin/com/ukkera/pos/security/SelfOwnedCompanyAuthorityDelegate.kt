package com.ukkera.pos.security

import java.util.concurrent.atomic.AtomicReference
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.CancellationException

/**
 * Issuer registry & workflow custody resolution, original & additional-branch installation
 * approval/arming/commit/acknowledgement, company root & inter-branch signing, and purchasing
 * policies ledger/CRUD for [AndroidSelfOwnedInstallationLifetime].
 */
internal class SelfOwnedCompanyAuthorityDelegate : SelfOwnedPurchasingPoliciesOwner {
    private lateinit var owner: AndroidSelfOwnedInstallationLifetime

    internal fun attach(lifetime: AndroidSelfOwnedInstallationLifetime) {
        check(!::owner.isInitialized)
        owner = lifetime
    }

    private var companyInstallation: AndroidLocalCompanyAuthority? = null
    private var desktopCompanyInstallation: SelfOwnedDesktopCompanyInstallationV2? = null
    private var desktopCompanyPolicies: SelfOwnedDesktopCompanyPolicyPublicationV2? = null
    private var companyKeys: LocalProvisionerNativeKeys? = null
    private var desktopCompanyKeys: SelfOwnedCompanyNativeKeysV2? = null
    internal val purchasingPolicyTrust: AtomicReference<NativePurchasingPolicyTrust?> = AtomicReference(null)
    private var purchasingPolicies: LocalCompanyPurchasingPolicies? = null

    internal fun clearVerifiedObservations() {
        desktopCompanyKeys?.clearVerifiedObservations()
        companyKeys?.clearVerifiedObservations()
    }

    /** Lightweight stat stamp of the already-open P1 registry without full directory scans. */
    internal fun businessPublicationsFileStampIfOpen(): Any? =
        owner.provisionerCandidate?.businessPublicationsFileStamp()

    /** Company/installer workflows are Android V1 registry only; other registries are UNSUPPORTED_PLATFORM. */
    internal fun sameOriginalIssuerRegistryNative(): LocalProvisionerRegistryStore {
        val actualEnvironment = requireNotNull(owner.environment)
        actualEnvironment.requireExistingOriginalObservation()
        owner.provisionerCandidate?.let {
            it.assertContinuity()
            return legacyCompanyRegistry(it)
        }
        val registry = owner.platform.provisionerRegistry(actualEnvironment, owner.work)
        owner.provisionerCandidate = registry // Retain before its original-only descriptor acquisition.
        registry.openExistingNative()
        return legacyCompanyRegistry(registry)
    }

    /**
     * Format-dispatched registry of the same original issuer. The registry's original format must be
     * the journal's (V1 Android, V2 Windows/macOS); nothing is re-tried as another version.
     */
    internal fun sameOriginalIssuerRegistryNeutral(): SelfOwnedOriginalRegistryStore {
        val actualEnvironment = requireNotNull(owner.environment)
        actualEnvironment.requireExistingOriginalObservation()
        val registry = owner.provisionerCandidate?.also { it.assertContinuity() }
            ?: owner.platform.provisionerRegistry(actualEnvironment, owner.work).also {
                owner.provisionerCandidate = it // Retain before its original-only descriptor acquisition.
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
    internal fun holdsCompanyContainer(registry: SelfOwnedOriginalRegistryStore): Boolean = when (registry) {
        is LocalProvisionerRegistryStore -> registry.companyBootstrapRecord() != null
        is SelfOwnedProvisionerRegistryStoreV2 -> registry.companyBootstrapRecordV2() != null
        else -> selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
    }

    /** Re-authenticates the original-only issuer through the registry's own format; V1 is unchanged. */
    internal fun requireOriginalOnlyIssuerNative(registry: SelfOwnedOriginalRegistryStore) {
        when (registry) {
            is LocalProvisionerRegistryStore -> requireLegacyOriginalIssuerNative(registry)
            is SelfOwnedProvisionerRegistryStoreV2 -> {
                check(registry.companyBootstrapRecordV2() == null)
                val bootstrap = registry.bootstrapRecordV2() ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                if (!bootstrap.installedTarget.matches(requireNotNull(owner.environment).installedTarget)) {
                    selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                }
                val keys = owner.platform.provisionerKeys(requireNotNull(owner.environment), registry, owner.work)
                keys.assertAllOriginalKeys()
                val state = registry.readOriginalRegistryState(keys) as? SelfOwnedOriginalRegistryState.V2
                    ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                requireOriginalIssuerRootNative(state.value.root)
                registry.assertContinuity()
            }
            else -> selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
        }
    }

    internal fun legacyCompanyRegistry(registry: SelfOwnedOriginalRegistryStore): LocalProvisionerRegistryStore =
        registry as? LocalProvisionerRegistryStore ?: selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)

    private fun requireOriginalIssuerRootNative(root: SelfOwnedSignedDocumentV1) {
        val expected = requireNotNull(owner.journal).originalIntent().source.root.copyWireBytes()
        val actual = root.copyWireBytes()
        try {
            if (!actual.contentEquals(expected)) selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        } finally {
            expected.fill(0)
            actual.fill(0)
        }
    }

    private fun requireLegacyOriginalIssuerNative(registry: LocalProvisionerRegistryStore) {
        // A genuine old original-only bootstrap is explicitly supported. Missing/corrupt
        // namespaces, files, keys or company state NEVER become benign employee absence.
        check(registry.companyBootstrapRecord() == null)
        val keys = owner.platform.provisionerKeys(requireNotNull(owner.environment), registry, owner.work).legacyProvisionerKeys()
        keys.assertAllOriginalKeys()
        val state = registry.readState(keys) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        requireOriginalIssuerRootNative(state.root)
        registry.assertContinuity()
    }

    internal fun isAdditionalBranchInstallation(): Boolean {
        val source = requireNotNull(owner.journal).originalIntent().source
        return source is SelfOwnedOriginalSource.V2 && source.value.packet.preparation.preparation.serial > 1L
    }

    internal fun requireAdditionalBranchOriginVerified() {
        check(isAdditionalBranchInstallation())
        requireNotNull(owner.signing).verifyOriginalSource()
    }

    private fun sameCompanyKeysNative(): LocalProvisionerNativeKeys {
        companyKeys?.let { return it }
        val registry = sameOriginalIssuerRegistryNative()
        val keys = owner.platform.provisionerKeys(requireNotNull(owner.environment), registry, owner.work).legacyProvisionerKeys()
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
    internal fun sameWorkflowCustodyNative(): SelfOwnedCompanyCustody {
        val actualEnvironment = requireNotNull(owner.environment)
        return when (val registry = sameOriginalIssuerRegistryNeutral()) {
            is LocalProvisionerRegistryStore -> {
                val keys = sameCompanyKeysNative()
                AndroidCompanyCustodyV1(
                    registry,
                    keys,
                    AndroidLocalInstallerAuthentication(actualEnvironment, registry, keys, owner.work, owner.companyIssuance),
                )
            }
            is SelfOwnedProvisionerRegistryStoreV2 -> {
                val keys = desktopCompanyKeys ?: owner.platform.provisionerKeys(actualEnvironment, registry, owner.work).let {
                    SelfOwnedCompanyAuthorityV2.requireCompanyKeys(it)
                }
                val custody = SelfOwnedDesktopCompanyCustodyV2(actualEnvironment, registry, keys, owner.work, owner.companyIssuance)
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
        val actualEnvironment = requireNotNull(owner.environment)
        return when (val registry = sameOriginalIssuerRegistryNeutral()) {
            is LocalProvisionerRegistryStore -> sameCompanyInstallationNative()
            is SelfOwnedProvisionerRegistryStoreV2 -> {
                val keys = desktopCompanyKeys ?: owner.platform.provisionerKeys(actualEnvironment, registry, owner.work).let {
                    SelfOwnedCompanyAuthorityV2.requireCompanyKeys(it)
                }
                val issuer = SelfOwnedDesktopCompanyInstallationV2(
                    actualEnvironment, registry, keys, owner.work,
                    requireNotNull(owner.historyAnchor), owner.companyIssuance,
                )
                if (desktopCompanyKeys == null) {
                    // Join to the ORIGINAL target's authenticated source, not merely matching company labels/IDs.
                    val state = SelfOwnedDesktopCompanyCustodyV2(
                        actualEnvironment, registry, keys, owner.work, owner.companyIssuance,
                    ).companyState() ?: localCompanyRefuse(LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED)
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
        val actualEnvironment = requireNotNull(owner.environment)
        val registry = sameOriginalIssuerRegistryNeutral() as? SelfOwnedProvisionerRegistryStoreV2 ?: return null
        val keys = desktopCompanyKeys ?: owner.platform.provisionerKeys(actualEnvironment, registry, owner.work).let {
            SelfOwnedCompanyAuthorityV2.requireCompanyKeys(it)
        }
        val issuer = SelfOwnedDesktopCompanyPolicyPublicationV2(actualEnvironment, registry, keys, owner.work, owner.companyIssuance)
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
        return AndroidLocalCompanyAuthority(
            requireNotNull(owner.environment),
            legacyCompanyRegistry(requireNotNull(owner.provisionerCandidate)),
            keys,
            owner.work,
            requireNotNull(owner.historyAnchor),
            owner.companyIssuance,
        ).also { companyInstallation = it }
    }

    internal suspend fun readOriginalInstallationHumanReference(): LocalInstallationHumanReferenceV2 = owner.historyOperation {
        sameOriginalInstallationIssuerNative().readOriginalInstallationHumanReference()
    }

    internal suspend fun readOriginalCompanyAuthority(): LocalCompanyAuthorityView = owner.historyOperation {
        sameOriginalInstallationIssuerNative().inspectCompanyAuthority()
    }

    internal suspend fun prepareOriginalInstallation(snapshot: LocalBranchInstallationSnapshotV2): LocalCompanyInstallationAction {
        val proposal = owner.historyOperation {
            val room = owner.roomAndRecovery
            check(room.roomDriver == null && room.roomFrame == null)
            requireNotNull(owner.historyAnchor).retainOriginalProposal(snapshot)
        }
        return owner.historyOperation {
            val room = owner.roomAndRecovery
            check(room.roomDriver == null && room.roomFrame == null)
            sameOriginalInstallationIssuerNative().prepareOriginalInstallationDefinition(proposal)
        }
    }

    internal suspend fun approveOriginalInstallation(
        action: LocalCompanyInstallationAction,
        headLogin: String,
        headSecret: CharArray,
    ): OriginalInstallationAttempt {
        try {
            return when (requireNotNull(owner.environment).originalFormat()) {
                SelfOwnedOriginalFormat.V1 -> approveAndroidOriginalInstallation(action, headLogin, headSecret)
                SelfOwnedOriginalFormat.V2 -> approveDesktopOriginalInstallation(action, headLogin, headSecret)
            }
        } finally {
            headSecret.fill('\u0000')
        }
    }

    internal suspend fun approveDesktopOriginalInstallation(
        action: LocalCompanyInstallationAction,
        headLogin: String,
        headSecret: CharArray,
    ): OriginalInstallationAttempt = approveOriginalInstallationWith(
        action = action,
        headLogin = headLogin,
        headSecret = headSecret,
        reserve = { act, login -> sameDesktopCompanyInstallationNative().reserveOriginalInstallationHead(act, login) },
        discardReserved = { it.discard() },
        derive = { res, secret -> sameDesktopCompanyInstallationNative().deriveOriginalInstallationHead(res, secret) },
        discardPrepared = { it.discard() },
        retainPrepared = { act, prep -> sameDesktopCompanyInstallationNative().retainPreparedOriginalInstallationIssuer(act, prep) },
        joinCurrent = { sameDesktopCompanyInstallationNative().joinCurrentRetainedInstallationApproval(it) },
    )

    internal suspend fun approveAndroidOriginalInstallation(
        action: LocalCompanyInstallationAction,
        headLogin: String,
        headSecret: CharArray,
    ): OriginalInstallationAttempt = approveOriginalInstallationWith(
        action = action,
        headLogin = headLogin,
        headSecret = headSecret,
        reserve = { act, login -> sameCompanyInstallationNative().reserveOriginalInstallationHead(act, login) },
        discardReserved = { it.discard() },
        derive = { res, secret -> sameCompanyInstallationNative().deriveOriginalInstallationHead(res, secret) },
        discardPrepared = { it.discard() },
        retainPrepared = { act, prep -> sameCompanyInstallationNative().retainPreparedOriginalInstallationIssuer(act, prep) },
        joinCurrent = { sameCompanyInstallationNative().joinCurrentRetainedInstallationApproval(it) },
    )

    private suspend fun <R : Any, P : Any> approveOriginalInstallationWith(
        action: LocalCompanyInstallationAction,
        headLogin: String,
        headSecret: CharArray,
        reserve: (LocalCompanyInstallationAction, String) -> R?,
        discardReserved: (R) -> Unit,
        derive: (R, CharArray) -> P,
        discardPrepared: (P) -> Unit,
        retainPrepared: (LocalCompanyInstallationAction, P?) -> OriginalInstallationAttempt,
        joinCurrent: (OriginalInstallationAttempt) -> Unit,
    ): OriginalInstallationAttempt {
        if (!selfOwnedPasswordInput(headSecret)) selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
        val reserved = owner.historyOperation(dispose = { it?.let(discardReserved) }) {
            reserve(action, headLogin)
        }
        try {
            val prepared = reserved?.let {
                owner.historyOperation(dispose = { proof -> discardPrepared(proof) }) {
                    val owned = headSecret.copyOf()
                    headSecret.fill('\u0000')
                    try {
                        derive(it, owned)
                    } finally {
                        owned.fill('\u0000')
                    }
                }
            }
            val attempt = try {
                owner.historyOperation {
                    retainPrepared(action, prepared)
                }
            } finally {
                prepared?.let(discardPrepared)
            }
            // The issuer proof is already durable. Resume the same exact attempt by
            // authenticating and joining it to target history under its own watchdog,
            // then sign through the live native anchor before delivering the result.
            return owner.historyOperation {
                joinCurrent(attempt)
                requireNotNull(owner.historyAnchor).signAndRetainOriginalTarget(attempt)
                try {
                    owner.work.platform.info("Original installation approval phase: target-retained")
                } catch (_: Throwable) {
                    /* Preserve the actual result if diagnostics fail. */
                }
                attempt
            }
        } finally {
            reserved?.let(discardReserved)
        }
    }

    internal suspend fun armOriginalInstallation(attempt: OriginalInstallationAttempt): Unit = owner.historyOperation {
        val room = owner.roomAndRecovery
        check(room.roomDriver == null && room.roomFrame == null)
        requireCurrentOriginalInstallationIssuer(attempt)
        requireNotNull(owner.historyAnchor).armOriginalSql(attempt)
    }

    internal suspend fun observeOriginalInstallationCommit(
        attempt: OriginalInstallationAttempt,
    ): LocalInstallationCommitFactsV2 = owner.historyOperation {
        val frame = checkNotNull(owner.roomAndRecovery.roomFrame)
        check(frame.nativeBegan && frame.nativeDisposition == SelfOwnedNativeSqlDisposition.UNKNOWN && !frame.finalized)
        val anchor = requireNotNull(owner.historyAnchor)
        requireCurrentOriginalInstallationIssuer(attempt)
        check(anchor.readOriginalInstallationAttempt(attempt) === attempt)
        val cut = anchor.snapshotOriginal()
        val facts = attempt.facts
        val sample = owner.historyClockSampleNative()
        // Keep distinct static failure locations for native diagnostics. No observed identity,
        // anchor, clock value or attempt fact is logged; every original condition remains.
        check(cut.record.attempt?.phase == NativeHistoryAttemptPhaseV2.DATABASE_BOUND)
        check(cut.record.parent == null)
        check(cut.record.pending == null)
        check(sample.issuerContextId == facts.issuerContextId)
        check(sample.moment.bootId == facts.monotonicBootId)
        check(sample.moment.elapsedMillis >= facts.observedElapsedMillis)
        check(sample.moment.elapsedMillis < facts.deadlineElapsedMillis)
        val wall = System.currentTimeMillis()
        check(wall >= 0)
        LocalInstallationCommitFactsV2(
            sample.issuerContextId, facts.nativeCustodyLifetimeId, sample.moment.bootId,
            sample.moment.elapsedMillis, wall, cut.recordDigest,
        )
    }

    private fun requireCurrentOriginalInstallationIssuer(attempt: OriginalInstallationAttempt) {
        when (requireNotNull(owner.environment).originalFormat()) {
            SelfOwnedOriginalFormat.V1 -> sameCompanyInstallationNative().requireCurrentRetainedInstallationApproval(attempt)
            SelfOwnedOriginalFormat.V2 -> if (isAdditionalBranchInstallation()) {
                requireAdditionalBranchOriginVerified()
            } else {
                sameDesktopCompanyInstallationNative().requireCurrentRetainedInstallationApproval(attempt)
            }
        }
    }

    internal suspend fun acknowledgeOriginalInstallation(): Unit = owner.historyOperation {
        val completion = requireNotNull(owner.historyAnchor).completedOriginalForIssuer()
        sameOriginalInstallationIssuerNative().acknowledgeOriginalInstallationReceipt(completion)
    }

    internal suspend fun approveAdditionalBranchInstallation(
        snapshot: LocalBranchInstallationSnapshotV2,
        authorizer: AdditionalBranchInstallationAuthorizerV2,
        headLogin: String,
        headSecret: CharArray,
    ): OriginalInstallationAttempt {
        try {
            val attempt = owner.historyOperation {
                val room = owner.roomAndRecovery
                check(room.roomDriver == null && room.roomFrame == null && isAdditionalBranchInstallation())
                val anchor = requireNotNull(owner.historyAnchor)
                val proposal = anchor.retainOriginalProposal(snapshot)
                anchor.reserveAdditionalBranchInstallationAttempt(proposal)
            }
            val humanProof = authorizer.approveAttempt(attempt.snapshot, attempt.facts, headLogin, headSecret)
            return owner.historyOperation {
                check(isAdditionalBranchInstallation())
                val anchor = requireNotNull(owner.historyAnchor)
                anchor.retainOriginalIssuerApproval(attempt, humanProof)
                anchor.signAndRetainOriginalTarget(attempt)
                attempt
            }
        } finally {
            headSecret.fill('\u0000')
        }
    }

    internal suspend fun acknowledgeAdditionalBranchInstallation(
        authorizer: AdditionalBranchInstallationAuthorizerV2,
    ) {
        val completion = owner.historyOperation {
            check(isAdditionalBranchInstallation())
            requireNotNull(owner.historyAnchor).completedOriginalForIssuer()
        }
        val ack = authorizer.acknowledgeCompletion(
            completion.snapshot, completion.facts, completion.approvals, completion.receipt, completion.childFacts,
        )
        owner.historyOperation {
            check(isAdditionalBranchInstallation())
            requireNotNull(owner.historyAnchor).retainOriginalIssuerAcknowledgement(completion, ack)
        }
    }

    internal suspend fun originalTargetPublicKeyHex(): String = owner.historyOperation {
        val point = requireNotNull(owner.signing).originalPoint()
        try {
            point.toHexString()
        } finally {
            point.fill(0)
        }
    }

    internal fun readOriginalCompanyRootIdentityNative(): OriginalCompanyRootIdentityV1 {
        val rootDoc = requireNotNull(owner.journal).originalIntent().source.root
        val bodyBytes = rootDoc.body()
        val body = try {
            SelfOwnedInstallationWireV1.decodeRoot(bodyBytes)
        } finally {
            bodyBytes.fill(0)
        }
        val point = body.rootPublicKey.copyBytes()
        return try {
            OriginalCompanyRootIdentityV1(
                rootId = body.rootId,
                rootDocumentDigest = PayloadDigest(selfOwnedPreparationDocumentDigest(rootDoc)),
                rootPublicKeyHex = point.toHexString(),
            )
        } finally {
            point.fill(0)
        }
    }

    internal suspend fun originalCompanyRootIdentity(): OriginalCompanyRootIdentityV1 = owner.historyOperation {
        readOriginalCompanyRootIdentityNative()
    }

    internal suspend fun signInterBranchTransferCommit(message: ByteArray): ByteArray = owner.historyOperation {
        requireInterBranchCommitSigningMessage(message)
        requireNotNull(owner.signing).signInterBranchTransferCommit(message)
    }

    /** Existing authenticated issuer ledger only; never inside a borrowed Room frame. */
    private fun readPurchasingPolicyLedgerNative(): Pair<NativePurchasingPolicyTrust, List<LocalPurchasingPublicationReference>> = try {
        if (owner.roomAndRecovery.roomFrame != null) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        // Android V1 reads its unchanged company registry; Windows/macOS read the V2 container. Either
        // authenticated read verified exact canonical originals, enrollment/delegation, the predecessor
        // sequence and BOTH actual P-256 signatures of every retained policy before this point.
        val desktop = sameDesktopCompanyPoliciesNative()
        val scope: BranchScope?
        val fingerprint: String
        val policies: List<LocalCompanyPolicyRecordV1>
        val continuity: () -> Unit
        if (desktop != null) {
            val state = desktop.readStateOrNull() ?: localCompanyRefuse(LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED)
            requireOriginalIssuerRootNative(state.original.root)
            scope = state.original.allocations.singleOrNull { it.body.serial == 1L }?.body?.coordinates?.scope
            fingerprint = desktop.rootFingerprint()
            policies = state.policies
            continuity = { requireNotNull(owner.provisionerCandidate).assertContinuity() }
        } else {
            val keys = sameCompanyKeysNative()
            val registry = legacyCompanyRegistry(requireNotNull(owner.provisionerCandidate))
            val state = registry.readCompanyState(keys) ?: localCompanyRefuse(LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED)
            requireOriginalIssuerRootNative(state.original.root)
            scope = state.original.allocations.singleOrNull()?.body?.coordinates?.scope
            fingerprint = AndroidP256Primitives.rootFingerprint(keys.rootBody())
            policies = state.policies
            continuity = { registry.assertContinuity() }
        }
        if (scope == null) localCompanyRefuse(LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED)
        val candidate = purchasingPolicyTrust.get() ?: NativePurchasingPolicyTrust(scope, fingerprint).also {
            check(purchasingPolicyTrust.compareAndSet(null, it))
        }
        check(candidate.scope == scope && candidate.rootFingerprint == fingerprint)
        if (owner.dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
        val completed = LocalCompanyPolicyPublicationCore.verifiedIssued(policies)
        val references = policies.map { LocalCompanyPolicyPublicationCore.ledgerReference(it) }
        continuity()
        if (owner.dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
        candidate.retainVerified(completed)
        candidate to references
    } catch (failure: Throwable) {
        // A failed/unknown ledger refresh cannot leave cached positive trust usable.
        purchasingPolicyTrust.get()?.retireNoIo()
        throw failure
    }

    /** Outside-slot failures deny the native owner first; caller cancellation revokes nothing. */
    private suspend fun <T> purchasingPolicyOperation(
        operational: Boolean,
        newIssuance: Boolean = false,
        secret: CharArray? = null,
        body: (CharArray?) -> T,
    ): LocalCompanyAuthorityResult<T> = try {
        owner.businessPublicationsDelegate.businessOperation(operational, newIssuance, secret, body = body).also { outcome ->
            if (outcome is LocalCompanyAuthorityResult.Unavailable) {
                when (outcome.nativeReason) {
                    SelfOwnedInstallationFailureV1.INVALID_APPLICATION, SelfOwnedInstallationFailureV1.USER_LOCKED,
                    SelfOwnedInstallationFailureV1.STATE_UNCERTAIN, SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN,
                    SelfOwnedInstallationFailureV1.NATIVE_RETIRED, SelfOwnedInstallationFailureV1.UNAVAILABLE ->
                        owner.denyDataUse()
                    else -> Unit
                }
            }
        }
    } catch (failure: CancellationException) {
        throw failure
    } catch (failure: Throwable) {
        owner.denyDataUse()
        throw failure
    }

    override suspend fun readOriginalPurchasingPolicies(): LocalCompanyAuthorityResult<LocalCompanyPurchasingPolicies> =
        purchasingPolicyOperation(operational = false) {
            val trust = readPurchasingPolicyLedgerNative().first
            purchasingPolicies ?: LocalCompanyPurchasingPolicies(owner, trust).also { purchasingPolicies = it }
        }

    override suspend fun preparePurchasingPolicy(proposal: LocalCompanyPolicyProposal): LocalCompanyAuthorityResult<LocalCompanyPolicyAction> =
        purchasingPolicyOperation(operational = true, newIssuance = true) {
            sameDesktopCompanyPoliciesNative()?.preparePolicyPublication(proposal)
                ?: sameCompanyInstallationNative().preparePolicyPublication(proposal)
        }

    override suspend fun approvePurchasingPolicy(
        action: LocalCompanyPolicyAction,
        login: String,
        secret: CharArray,
    ): LocalCompanyAuthorityResult<LocalCompanyPolicyPublication> {
        try {
            return purchasingPolicyOperation(operational = true, newIssuance = true, secret = secret) { owned ->
                val secretOwned = requireNotNull(owned)
                val desktop = sameDesktopCompanyPoliciesNative()
                (desktop?.approvePolicyPublication(action, login, secretOwned)
                    ?: sameCompanyInstallationNative().approvePolicyPublication(action, login, secretOwned)).also {
                    readPurchasingPolicyLedgerNative()
                }
            }
        } finally {
            secret.fill('\u0000')
        }
    }

    override suspend fun recoverPurchasingPolicy(originalActionId: DomainId): LocalCompanyAuthorityResult<LocalCompanyPolicyPublication> =
        purchasingPolicyOperation(operational = true) {
            (sameDesktopCompanyPoliciesNative()?.recoverPolicyPublication(originalActionId)
                ?: sameCompanyInstallationNative().recoverPolicyPublication(originalActionId)).also {
                readPurchasingPolicyLedgerNative()
            }
        }

    override suspend fun retainedPurchasingPolicies(): LocalCompanyAuthorityResult<List<LocalPurchasingPublicationReference>> =
        purchasingPolicyOperation(operational = true) { readPurchasingPolicyLedgerNative().second }
}
