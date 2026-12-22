package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.algorithms.EdDSA
import dev.whyoleg.cryptography.providers.cryptokit.CryptoKit
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val IOS_BUSINESS_PUBLICATIONS_FILE = "ios-business-publications.enc"
private const val IOS_CATALOG_BATCHES_FILE = "ios-catalog-batches.enc"
private const val IOS_CATALOG_BATCHES_MAX_PLAINTEXT_BYTES =
    CompanyCatalogBatchProfileV1.MAXIMUM_PACKED_DIGEST_BYTES + 256 * 1024
private const val IOS_CATALOG_BATCHES_MAX_FILE_BYTES =
    IOS_CATALOG_BATCHES_MAX_PLAINTEXT_BYTES + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES
private const val IOS_BUSINESS_PUBLICATIONS_MAX_FILE_BYTES =
    CompanyBusinessPublicationProfileV1.MAXIMUM_PLAINTEXT_BYTES + SelfOwnedIosNativeProfileV1.AES_GCM_ENVELOPE_OVERHEAD_BYTES

internal data class IosCompanyPublicationSnapshot(
    val bootstrap: SelfOwnedCompanyBootstrapView,
    val head: LocalCompanyHeadAccountV1,
    val rootKeyId: DomainId,
    val rootPublicPointHex: String,
    val rootFingerprint: String,
    val protection: SelfOwnedKeyProtectionV1,
)

private class IosPublicationHeadApproval(
    val owner: IosBusinessPublicationCustody,
    val actionId: DomainId,
    val digest: PayloadDigest,
    override val accountRevision: Long,
    override val credentialRevision: Long,
    override val boot: Int,
    override val expires: Long,
) : NativeBusinessPublicationApproval {
    override fun toString(): String = "IosPublicationHeadApproval([REDACTED])"
}

/**
 * Genuine ephemeral Apple CryptoKit Ed25519 signing key for one iOS company business publication
 * or catalog batch ceremony. The private key is never persisted or exported and is discarded on
 * every outcome.
 */
private class IosPublicationContentKey : NativeBusinessPublicationContentKey {
    private var keyPair: EdDSA.KeyPair? = CryptographyProvider.CryptoKit.get(EdDSA)
        .keyPairGenerator(EdDSA.Curve.Ed25519)
        .generateKeyBlocking()
    private var point: ByteArray? = null
    private var cleared = false

    override fun publicPoint(): ByteArray {
        check(!cleared)
        val pair = checkNotNull(keyPair)
        val generated = pair.publicKey.encodeToByteArrayBlocking(EdDSA.PublicKey.Format.RAW)
        if (generated.size != 32) {
            generated.fill(0)
            selfOwnedFail(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        }
        check(point == null)
        point = generated.copyOf()
        return generated
    }

    override fun sign(content: ByteArray): ByteArray {
        check(!cleared)
        val pair = checkNotNull(keyPair)
        val signature = pair.privateKey.signatureGenerator().generateSignatureBlocking(content)
        if (signature.size != 64) {
            signature.fill(0)
            selfOwnedFail(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        }
        return signature
    }

    override fun clear() {
        cleared = true
        keyPair = null
        point?.fill(0)
        point = null
    }
}

/**
 * Genuine iOS native custody adapter for [LocalCompanyBusinessPublicationCore].
 *
 * Uses:
 * - Apple Keychain P-256 original company root key (`IosSelfOwnedSigningKey`) for root endorsement,
 * - Apple CryptoKit Ed25519 (`IosPublicationContentKey` + `iosVerifyEd25519`) for canonical content signing/verification,
 * - real PBKDF2-SHA256 + Keychain pepper company-head password authentication (`IosSelfOwnedEnrollmentSource`), and
 * - AES-256-GCM encrypted, atomically replaced ledgers inside the owned [IosPrivateNamespaceLease].
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosBusinessPublicationCustody(
    private val composition: SelfOwnedIosCompositionNamespaceV1,
    private val targetBinding: SelfOwnedIosInstalledTargetBindingV1,
    private val lease: IosPrivateNamespaceLease,
    private val metaKey: IosSelfOwnedStorageKey,
    private val containerBase: String,
    private val appIdGroup: String?,
    private val isSimulatorFixture: Boolean,
    private val isActive: () -> Boolean,
    private val isNewIssuanceAllowed: () -> Boolean,
) : NativeBusinessPublicationCustody {
    private val bootSession = IosOriginalBootSession.observe()
    private val publicationJournalScope: String =
        "pub-" + sha256(
            "ukkera.ios.business-publications-scope/v1|${composition.directoryLabel}|${targetBinding.target.bundleIdentifier}"
                .encodeToByteArray(),
        ).value.take(32)
    private val publicationsAad: ByteArray =
        "ukkera.ios.business-publications/v1|${composition.directoryLabel}|${targetBinding.target.bundleIdentifier}"
            .encodeToByteArray()
    private val batchesAad: ByteArray =
        "ukkera.ios.catalog-batches/v1|${composition.directoryLabel}|${targetBinding.target.bundleIdentifier}"
            .encodeToByteArray()

    private fun readSnapshot(): IosCompanyPublicationSnapshot =
        IosSelfOwnedEnrollmentSource.readCompanyPublicationSnapshot(
            composition = composition,
            targetBinding = targetBinding,
            containerBase = containerBase,
            appIdGroup = appIdGroup,
            isSimulatorFixture = isSimulatorFixture,
        ) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)

    override fun requireOriginalObservation() {
        if (!isActive()) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        assertContinuity()
    }

    override fun requireNewIssuance() {
        requireOriginalObservation()
        if (!isNewIssuanceAllowed()) selfOwnedFail(SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN)
    }

    override fun assertContinuity() {
        if (!isActive()) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        try {
            lease.assertContinuity()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
    }

    override val boot: Int get() = 1
    override fun clock(): Long = bootSession.elapsedMillis()
    override fun elapsedMillis(): Long = bootSession.elapsedMillis()
    override fun info(message: String) = Unit
    override fun newId(): DomainId = DomainId.random()

    override fun companyOriginal(): SelfOwnedCompanyBootstrapView? {
        requireOriginalObservation()
        return IosSelfOwnedEnrollmentSource.readCompanyPublicationSnapshot(
            composition = composition,
            targetBinding = targetBinding,
            containerBase = containerBase,
            appIdGroup = appIdGroup,
            isSimulatorFixture = isSimulatorFixture,
        )?.bootstrap
    }

    override fun businessState(): NativeBusinessPublicationCompany {
        requireOriginalObservation()
        return NativeBusinessPublicationCompany(readSnapshot().head, serialCustody = null)
    }

    override fun rootFingerprint(): String {
        requireOriginalObservation()
        return readSnapshot().rootFingerprint
    }

    override fun readBusinessPublications(): NativeCompanyBusinessPublicationStateV1? {
        requireOriginalObservation()
        val sealed = try {
            lease.readJournalFile(
                publicationJournalScope,
                IOS_BUSINESS_PUBLICATIONS_FILE,
                IOS_BUSINESS_PUBLICATIONS_MAX_FILE_BYTES,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        } ?: return null
        val plain = try {
            metaKey.openJournal(sealed, publicationsAad, CompanyBusinessPublicationProfileV1.MAXIMUM_PLAINTEXT_BYTES)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
        val state = try {
            NativeCompanyBusinessPublicationWireV1.decode(plain)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        } finally {
            plain.fill(0)
        }
        val snapshot = readSnapshot()
        val expectedCompany = CompanyScope(
            snapshot.bootstrap.original.organizationId,
            snapshot.bootstrap.original.companyId,
        )
        for (record in state.records) {
            if (record.company != expectedCompany) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            if (record.phase == CompanyBusinessPublicationPhase.COMPLETED) {
                verifyBusinessPublicationWithSnapshot(record, snapshot)
            }
        }
        return state
    }

    override fun retainBusinessPublications(
        next: NativeCompanyBusinessPublicationStateV1,
    ): NativeCompanyBusinessPublicationStateV1 {
        requireOriginalObservation()
        val previous = readBusinessPublications()
        try {
            NativeCompanyBusinessPublicationWireV1.validateTransition(previous, next)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
        val snapshot = readSnapshot()
        for (record in next.records) {
            if (record.phase == CompanyBusinessPublicationPhase.COMPLETED) {
                verifyBusinessPublicationWithSnapshot(record, snapshot)
            }
        }
        val encoded = NativeCompanyBusinessPublicationWireV1.encodeWithCompletionCapacity(next)
        try {
            val sealed = metaKey.sealJournal(encoded, publicationsAad, CompanyBusinessPublicationProfileV1.MAXIMUM_PLAINTEXT_BYTES)
            lease.replaceJournalFileAtomic(
                publicationJournalScope,
                IOS_BUSINESS_PUBLICATIONS_FILE,
                sealed,
                IOS_BUSINESS_PUBLICATIONS_MAX_FILE_BYTES,
            )
        } catch (failure: SelfOwnedFailureV1) {
            throw failure
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        } finally {
            encoded.fill(0)
        }
        val readBack = readBusinessPublications() ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        if (readBack != next) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        return readBack
    }

    override fun readCatalogBatches(): NativeCatalogBatchStateV1? {
        requireOriginalObservation()
        val sealed = try {
            lease.readJournalFile(
                publicationJournalScope,
                IOS_CATALOG_BATCHES_FILE,
                IOS_CATALOG_BATCHES_MAX_FILE_BYTES,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        } ?: return null
        val plain = try {
            metaKey.openJournal(sealed, batchesAad, IOS_CATALOG_BATCHES_MAX_PLAINTEXT_BYTES)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
        val state = try {
            NativeCatalogBatchWireV1.decode(plain)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        } finally {
            plain.fill(0)
        }
        val snapshot = readSnapshot()
        val expectedCompany = CompanyScope(
            snapshot.bootstrap.original.organizationId,
            snapshot.bootstrap.original.companyId,
        )
        for (record in state.records) {
            if (record.company != expectedCompany) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            verifyCatalogBatchWithSnapshot(record, snapshot)
        }
        return state
    }

    override fun retainCatalogBatches(next: NativeCatalogBatchStateV1): NativeCatalogBatchStateV1 {
        requireOriginalObservation()
        val previous = readCatalogBatches()
        try {
            NativeCatalogBatchWireV1.validateTransition(previous, next)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
        val snapshot = readSnapshot()
        for (record in next.records) {
            verifyCatalogBatchWithSnapshot(record, snapshot)
        }
        val encoded = NativeCatalogBatchWireV1.encode(next)
        try {
            val sealed = metaKey.sealJournal(encoded, batchesAad, IOS_CATALOG_BATCHES_MAX_PLAINTEXT_BYTES)
            lease.replaceJournalFileAtomic(
                publicationJournalScope,
                IOS_CATALOG_BATCHES_FILE,
                sealed,
                IOS_CATALOG_BATCHES_MAX_FILE_BYTES,
            )
        } catch (failure: SelfOwnedFailureV1) {
            throw failure
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        } finally {
            encoded.fill(0)
        }
        val readBack = readCatalogBatches() ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        if (readBack != next) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        return readBack
    }

    override fun signCatalogBatchEndorsement(
        record: NativeCatalogBatchRecordV1,
        approval: NativeBusinessPublicationApproval,
    ): ByteArray {
        requireNewIssuance()
        val snapshot = readSnapshot()
        val actionMessage = NativeCatalogBatchWireV1.actionMessage(
            record.originalActionId,
            record.company,
            record.batchId,
            record.keyId,
            record.itemCount,
            record.itemsCommitmentDigest,
            snapshot.bootstrap,
        )
        val actionDigest = try { sha256(actionMessage) } finally { actionMessage.fill(0) }
        requirePublicationStillCurrent(approval, record.originalActionId, actionDigest)
        val endorsementMessage = NativeCatalogBatchWireV1.endorsementMessage(record, snapshot.bootstrap)
        return try {
            IosSelfOwnedEnrollmentSource.signRootEndorsementForPublication(
                composition = composition,
                targetBinding = targetBinding,
                containerBase = containerBase,
                appIdGroup = appIdGroup,
                isSimulatorFixture = isSimulatorFixture,
                endorsementMessage = endorsementMessage,
            ) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        } finally {
            endorsementMessage.fill(0)
        }
    }

    override fun verifyCatalogBatch(record: NativeCatalogBatchRecordV1) {
        requireOriginalObservation()
        verifyCatalogBatchWithSnapshot(record, readSnapshot())
    }

    private fun verifyCatalogBatchWithSnapshot(
        record: NativeCatalogBatchRecordV1,
        snapshot: IosCompanyPublicationSnapshot,
    ) {
        val endorsementMessage = NativeCatalogBatchWireV1.endorsementMessage(record, snapshot.bootstrap)
        val rootPoint = IosP256LowS.hexToBytes(snapshot.rootPublicPointHex)
        val endorsementSig = record.rootEndorsement.copyBytes()
        val ok = try {
            IosSelfOwnedSigningKey.verifyDomainSeparatedLowSP1363(
                publicPoint65 = rootPoint,
                domain = SelfOwnedIosNativeProfileV1.JOURNAL_SIGNATURE_DOMAIN,
                payload = endorsementMessage,
                signatureP1363 = endorsementSig,
            )
        } finally {
            endorsementMessage.fill(0)
            rootPoint.fill(0)
            endorsementSig.fill(0)
        }
        if (!ok) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
    }

    override fun readOriginalSerialCustody(): OriginalLocalSerialCustodyReferenceV1 =
        selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)

    override fun recoverOriginalSerialCustody(originalActionId: DomainId): OriginalLocalSerialCustodyReferenceV1 =
        selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)

    override fun actualSerialIssuerOrigin(original: OriginalNativeHistorySnapshot): LocalCompanySerialIssuerOriginV1 =
        selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)

    override fun devicePairingReservedIdentityIds(): Set<DomainId> = emptySet()

    override fun readEmployeeEnrollments(): NativeEmployeeEnrollmentStateV1? = null

    override fun authenticatePublication(
        actionId: DomainId,
        digest: PayloadDigest,
        login: String,
        secret: CharArray,
        deadline: Long,
    ): NativeBusinessPublicationApproval {
        requireNewIssuance()
        if (!selfOwnedPasswordInput(secret)) selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
        try {
            selfOwnedLogin(login)
        } catch (_: IllegalArgumentException) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
        }
        if (clock() >= deadline) selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        val snapshot = readSnapshot()
        if (!snapshot.head.enabled) selfOwnedFail(SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN)
        val authFailure = IosSelfOwnedEnrollmentSource.verifyHeadCredentialsForPublication(
            composition = composition,
            targetBinding = targetBinding,
            containerBase = containerBase,
            appIdGroup = appIdGroup,
            isSimulatorFixture = isSimulatorFixture,
            headLogin = login,
            headSecret = secret,
            bootSession = bootSession,
        )
        if (authFailure != null) selfOwnedFail(authFailure)
        if (clock() >= deadline) selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        return IosPublicationHeadApproval(
            owner = this,
            actionId = actionId,
            digest = digest,
            accountRevision = snapshot.head.accountRevision,
            credentialRevision = snapshot.head.credentialRevision,
            boot = boot,
            expires = deadline,
        )
    }

    override fun requirePublicationStillCurrent(
        approval: NativeBusinessPublicationApproval,
        actionId: DomainId,
        digest: PayloadDigest,
    ) {
        requireNewIssuance()
        val actual = approval as? IosPublicationHeadApproval
            ?: selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
        val snapshot = readSnapshot()
        if (actual.owner !== this || actual.actionId != actionId || actual.digest != digest ||
            actual.accountRevision != snapshot.head.accountRevision ||
            actual.credentialRevision != snapshot.head.credentialRevision ||
            actual.boot != boot || clock() >= actual.expires || !snapshot.head.enabled
        ) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
        }
    }

    override fun signBusinessPublicationEndorsement(
        record: NativeCompanyBusinessPublicationRecordV1,
        approval: NativeBusinessPublicationApproval,
    ): ByteArray {
        requireNewIssuance()
        val snapshot = readSnapshot()
        val actionMessage = NativeCompanyBusinessPublicationWireV1.actionMessage(record, snapshot.bootstrap)
        val actionDigest = try { sha256(actionMessage) } finally { actionMessage.fill(0) }
        requirePublicationStillCurrent(approval, record.originalActionId, actionDigest)
        val endorsementMessage = NativeCompanyBusinessPublicationWireV1.endorsementMessage(record, snapshot.bootstrap)
        return try {
            IosSelfOwnedEnrollmentSource.signRootEndorsementForPublication(
                composition = composition,
                targetBinding = targetBinding,
                containerBase = containerBase,
                appIdGroup = appIdGroup,
                isSimulatorFixture = isSimulatorFixture,
                endorsementMessage = endorsementMessage,
            ) ?: selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        } finally {
            endorsementMessage.fill(0)
        }
    }

    override fun verifyBusinessPublication(record: NativeCompanyBusinessPublicationRecordV1) {
        requireOriginalObservation()
        verifyBusinessPublicationWithSnapshot(record, readSnapshot())
    }

    private fun verifyBusinessPublicationWithSnapshot(
        record: NativeCompanyBusinessPublicationRecordV1,
        snapshot: IosCompanyPublicationSnapshot,
    ) {
        val endorsementMessage = NativeCompanyBusinessPublicationWireV1.endorsementMessage(record, snapshot.bootstrap)
        val rootPoint = IosP256LowS.hexToBytes(snapshot.rootPublicPointHex)
        val endorsementSig = record.rootEndorsement.copyBytes()
        val endorsementOk = try {
            IosSelfOwnedSigningKey.verifyDomainSeparatedLowSP1363(
                publicPoint65 = rootPoint,
                domain = SelfOwnedIosNativeProfileV1.JOURNAL_SIGNATURE_DOMAIN,
                payload = endorsementMessage,
                signatureP1363 = endorsementSig,
            )
        } finally {
            endorsementMessage.fill(0)
            rootPoint.fill(0)
            endorsementSig.fill(0)
        }
        if (!endorsementOk) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        if (record.phase == CompanyBusinessPublicationPhase.COMPLETED) {
            val publicKey = record.publicKey.copyBytes()
            val content = record.content.copyBytes()
            val signature = record.contentSignature.copyBytes()
            val contentOk = try {
                iosVerifyEd25519(publicKey, content, signature)
            } finally {
                publicKey.fill(0)
                content.fill(0)
                signature.fill(0)
            }
            if (!contentOk) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
    }

    override fun newContentKey(): NativeBusinessPublicationContentKey = IosPublicationContentKey()
}

@OptIn(ExperimentalForeignApi::class)
internal class IosLocalCompanyBusinessPublicationsController(
    private val custody: IosBusinessPublicationCustody,
) : LocalCompanyBusinessPublicationController, LocalCompanyCatalogBatchController {
    private val gate = Mutex()
    private val core = LocalCompanyBusinessPublicationCore(custody) {
        selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
    }

    suspend fun openPublications(): LocalCompanyAuthorityResult<LocalCompanyBusinessPublications> =
        runResult {
            val trust = core.readTrust()
            LocalCompanyBusinessPublications(this, trust)
        }

    override suspend fun prepare(
        proposal: CompanyBusinessPublicationProposal,
    ): LocalCompanyAuthorityResult<CompanyBusinessPublicationAction> =
        runResult { core.prepare(proposal) }

    override suspend fun approve(
        action: CompanyBusinessPublicationAction,
        headLogin: String,
        headSecret: CharArray,
    ): LocalCompanyAuthorityResult<CompanyBusinessPublicationOutput> =
        try {
            runResult { core.approve(action, headLogin, headSecret) }
        } finally {
            headSecret.fill('\u0000')
        }

    override suspend fun recover(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<CompanyBusinessPublicationOutput> =
        runResult { core.recover(originalActionId) }

    override suspend fun review(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<CompanyBusinessPublicationAction> =
        runResult { core.review(originalActionId) }

    override suspend fun retained(): LocalCompanyAuthorityResult<List<CompanyBusinessPublicationReference>> =
        runResult { core.retained() }

    override suspend fun publishCatalogBatch(
        proposal: CompanyCatalogBatchProposal,
        headLogin: String,
        headSecret: CharArray,
    ): LocalCompanyAuthorityResult<CompanyCatalogBatchOutput> =
        try {
            runResult { core.publishCatalogBatch(proposal, headLogin, headSecret) }
        } finally {
            headSecret.fill('\u0000')
        }

    private suspend fun <T> runResult(block: () -> T): LocalCompanyAuthorityResult<T> = gate.withLock {
        try {
            LocalCompanyAuthorityResult.Value(block())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: LocalCompanyAuthorityRefusal) {
            LocalCompanyAuthorityResult.Unavailable(failure.reason)
        } catch (failure: SelfOwnedFailureV1) {
            LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, failure.reason)
        } catch (_: Throwable) {
            LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.STATE_UNCERTAIN,
            )
        }
    }
}
