package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import platform.Foundation.NSRecursiveLock
import kotlin.coroutines.cancellation.CancellationException

@OptIn(ExperimentalForeignApi::class)
internal class IosLocalProvisionerV1(
    private val composition: SelfOwnedIosCompositionNamespaceV1,
    private val targetBinding: SelfOwnedIosInstalledTargetBindingV1,
    private val lease: IosPrivateNamespaceLease,
    private val stateKey: IosSelfOwnedStorageKey,
    private val pepperKey: IosSelfOwnedStorageKey,
    private val pepperKeyId: DomainId,
    private val appIdGroup: String?,
    private val isSimulatorFixture: Boolean,
    private val laneSyncLock: NSRecursiveLock = NSRecursiveLock(),
    private val onConfirmedClose: (IosLocalProvisionerV1) -> Unit,
    private val onUncertainClose: () -> Unit = {},
) : LocalProvisioner, LocalCompanyAuthority {
    private val gate = Mutex()
    private var closed = false
    private var closeConfirmed = false
    private var issuanceDenied = false
    private var headDenied = false
    private val aad: ByteArray =
        "ukkera.ios.provisioner.state/v1|${composition.directoryLabel}|${targetBinding.target.bundleIdentifier}".encodeToByteArray()

    internal class BorrowedResult<T>(val value: T)

    internal fun isCloseConfirmed(): Boolean = laneSyncLock.withRecursiveLock { closeConfirmed }

    internal fun <T> tryBorrowLane(
        block: (IosPrivateNamespaceLease, IosSelfOwnedStorageKey, IosSelfOwnedStorageKey, DomainId) -> T,
    ): BorrowedResult<T>? = laneSyncLock.withRecursiveLock {
        if (closed) null else BorrowedResult(block(lease, stateKey, pepperKey, pepperKeyId))
    }

    override val companyAuthority: LocalCompanyAuthority get() = this
    override val issuesNativePreparationIosV1: Boolean get() = true

    private fun readStateLocked(): IosProvisionerPersistedStateV1? = laneSyncLock.withRecursiveLock {
        check(!closed) { "iOS provisioner is closed" }
        lease.assertContinuity()
        val sealed = lease.readFile("ios-provisioner-state.enc", SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
            ?: return@withRecursiveLock null
        val plain = stateKey.open(sealed, aad)
        try {
            iosSetupCustodyJson.decodeFromString<IosProvisionerPersistedStateV1>(plain.decodeToString())
        } finally { plain.fill(0) }
    }

    private fun writeStateLocked(state: IosProvisionerPersistedStateV1) = laneSyncLock.withRecursiveLock {
        check(!closed) { "iOS provisioner is closed" }
        lease.assertContinuity()
        val plain = iosSetupCustodyJson.encodeToString(state).encodeToByteArray()
        try {
            val sealed = stateKey.seal(plain, aad)
            lease.replaceFileAtomic("ios-provisioner-state.enc", sealed, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
        } finally { plain.fill(0) }
    }

    private fun openKey(rootId: DomainId, keyId: DomainId, protection: SelfOwnedKeyProtectionV1, expectedPubHex: String?): IosSelfOwnedSigningKey {
        val binding = IosSelfOwnedSigningKeyBinding(composition, rootId, keyId, appIdGroup)
        return if (expectedPubHex == null) {
            IosSelfOwnedSigningKey.createAfterForcedIntent(binding, protection)
        } else {
            IosSelfOwnedSigningKey.reopenExistingOnly(binding, protection, IosP256LowS.hexToBytes(expectedPubHex))
        }
    }

    private fun toCompanyView(s: IosProvisionerPersistedStateV1): LocalProvisionerCompanyView =
        LocalProvisionerCompanyView(
            rootId = DomainId(s.rootId),
            organizationId = DomainId(s.organizationId),
            companyId = DomainId(s.companyId),
            companyName = s.companyName,
            responsiblePersonName = s.responsiblePersonName,
            installerLogin = s.installerLogin,
            rootFingerprint = s.rootFingerprint,
            protection = SelfOwnedKeyProtectionV1.valueOf(s.protection),
            issuanceEnabled = s.issuanceEnabled && !issuanceDenied,
        )

    private fun toAuthorityView(s: IosProvisionerPersistedStateV1): LocalCompanyAuthorityView =
        LocalCompanyAuthorityView(
            rootId = DomainId(s.rootId),
            organizationId = DomainId(s.organizationId),
            companyId = DomainId(s.companyId),
            companyName = s.companyName,
            rootFingerprint = s.rootFingerprint,
            protection = SelfOwnedKeyProtectionV1.valueOf(s.protection),
            headAuthorityId = DomainId(s.headAuthorityId),
            headEnrollmentId = DomainId(s.headEnrollmentId),
            headName = s.headName,
            headLogin = s.headLogin,
            headAccountRevision = Revision(s.headAccountRevision),
            headCredentialRevision = Revision(s.headCredentialRevision),
            headEnabled = s.headEnabled && !headDenied,
            policyIssuanceEnabled = s.policyIssuanceEnabled && !headDenied,
            installationIssuanceEnabled = s.installationIssuanceEnabled && !headDenied,
            foundingBodyDigest = PayloadDigest(s.foundingBodyDigestHex),
        )

    private fun toFoundingAction(s: IosProvisionerPersistedStateV1): LocalCompanyFoundingAction =
        LocalCompanyFoundingAction(
            owner = this,
            originalId = DomainId(s.foundingActionId),
            companyName = s.companyName,
            installerName = s.responsiblePersonName,
            installerLogin = s.installerLogin,
            headName = s.headName,
            headLogin = s.headLogin,
            headLifetime = LocalCompanyHeadLifetimeV1.UNTIL_LOCAL_DISABLE,
            rootFingerprint = s.rootFingerprint,
            organizationId = DomainId(s.organizationId),
            companyId = DomainId(s.companyId),
            headAuthorityId = DomainId(s.headAuthorityId),
            headEnrollmentId = DomainId(s.headEnrollmentId),
            protection = SelfOwnedKeyProtectionV1.valueOf(s.protection),
            enrollmentRetained = s.enrollmentRetained,
            boot = 1,
            expiresElapsedMillis = Long.MAX_VALUE / 2,
        )

    private fun toBranchPendingAction(s: IosProvisionerPersistedStateV1): LocalProvisionerPendingAction? {
        val actionId = s.branchActionId ?: return null
        val branchName = s.branchName ?: return null
        val coords = s.coordinatesIds?.let(::decodeIosAllocationCoordinates) ?: return null
        return LocalProvisionerPendingAction(
            owner = this,
            originalId = DomainId(actionId),
            kind = LocalProvisionerActionKind.PREPARE_ORIGINAL_BRANCH,
            companyName = s.companyName,
            responsiblePersonName = s.responsiblePersonName,
            installerLogin = s.installerLogin,
            branchName = branchName,
            rootFingerprint = s.rootFingerprint,
            protection = SelfOwnedKeyProtectionV1.valueOf(s.protection),
            organizationId = DomainId(s.organizationId),
            companyId = DomainId(s.companyId),
            allocation = coords,
            installedTarget = targetBinding,
            boot = 1,
            expiresElapsedMillis = Long.MAX_VALUE / 2,
        )
    }

    override suspend fun inspect(): LocalProvisionerInspection = gate.withLock {
        try {
            val state = readStateLocked() ?: return@withLock LocalProvisionerInspection.Unenrolled
            if (!state.enrollmentRetained) {
                return@withLock LocalProvisionerInspection.FoundingPending(
                    LocalProvisionerPendingAction(
                        owner = this,
                        originalId = DomainId(state.foundingActionId),
                        kind = LocalProvisionerActionKind.FOUND_NEW_COMPANY,
                        companyName = state.companyName,
                        responsiblePersonName = state.responsiblePersonName,
                        installerLogin = state.installerLogin,
                        branchName = null,
                        rootFingerprint = state.rootFingerprint,
                        protection = SelfOwnedKeyProtectionV1.valueOf(state.protection),
                        organizationId = DomainId(state.organizationId),
                        companyId = DomainId(state.companyId),
                        allocation = null,
                        installedTarget = targetBinding,
                        boot = 1,
                        expiresElapsedMillis = Long.MAX_VALUE / 2,
                    ),
                )
            }
            LocalProvisionerInspection.Enrolled(
                company = toCompanyView(state),
                originalAction = toBranchPendingAction(state),
                originalGrantRetained = state.preparationDocumentHex != null,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            LocalProvisionerInspection.Unavailable(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
    }

    override suspend fun prepareNewCompany(facts: SelfOwnedCompanyFactsV1): LocalProvisionerPreparation =
        LocalProvisionerPreparation.Unavailable(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)

    override suspend fun completeNewCompany(action: LocalProvisionerPendingAction, secret: CharArray): LocalProvisionerEnrollment {
        secret.fill('\u0000')
        return LocalProvisionerEnrollment.Unavailable(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
    }

    override suspend fun inspectCompanyAuthority(): LocalCompanyAuthorityResult<LocalCompanyAuthorityView> = gate.withLock {
        try {
            val state = readStateLocked()
                ?: return@withLock LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.HEAD_ENROLLMENT_REQUIRED)
            if (!state.enrollmentRetained) {
                return@withLock LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.HEAD_ENROLLMENT_REQUIRED)
            }
            LocalCompanyAuthorityResult.Value(toAuthorityView(state))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
        }
    }

    override suspend fun readOriginalCompanyAndHeadAction(): LocalCompanyAuthorityResult<LocalCompanyFoundingAction> = gate.withLock {
        try {
            val state = readStateLocked()
                ?: return@withLock LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.ORIGINAL_KEY_PREPARATION_REQUIRED)
            LocalCompanyAuthorityResult.Value(toFoundingAction(state))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
        }
    }

    override suspend fun resumeOriginalCompanyAndHead(): LocalCompanyAuthorityResult<LocalCompanyFoundingAction> =
        readOriginalCompanyAndHeadAction()

    override suspend fun readOriginalInstallationHumanReference(): LocalCompanyAuthorityResult<LocalInstallationHumanReferenceV2> = gate.withLock {
        try {
            val state = readStateLocked()
                ?: return@withLock LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.HEAD_ENROLLMENT_REQUIRED)
            val rootDocHex = state.rootDocumentHex
                ?: return@withLock LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.HEAD_ENROLLMENT_REQUIRED)
            val rootDigest = sha256(IosP256LowS.hexToBytes(rootDocHex))
            LocalCompanyAuthorityResult.Value(
                LocalInstallationHumanReferenceV2(
                    rootId = DomainId(state.rootId),
                    rootKeyId = DomainId(state.rootKeyId),
                    rootDocumentDigest = rootDigest,
                    foundingActionId = DomainId(state.foundingActionId),
                    foundingBodyDigest = PayloadDigest(state.foundingBodyDigestHex),
                    headAuthorityId = DomainId(state.headAuthorityId),
                    headEnrollmentId = DomainId(state.headEnrollmentId),
                    headInstallationKeyId = DomainId(state.headInstallationKeyId),
                    headInstallationPublicKey = IosP256LowS.hexToBytes(state.headPublicPointHex),
                ),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
        }
    }

    override suspend fun prepareNewCompanyAndHead(facts: LocalCompanyFoundingFactsV1): LocalCompanyAuthorityResult<LocalCompanyFoundingAction> = gate.withLock {
        laneSyncLock.withRecursiveLock {
        try {
            if (readStateLocked() != null) {
                return@withRecursiveLock LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.ORIGINAL_KEY_PREPARATION_REQUIRED,
                    SelfOwnedInstallationFailureV1.ALREADY_ENROLLED,
                )
            }
            val protection = facts.company.protection
            val rootId = DomainId.random()
            val rootKeyId = DomainId.random()
            val issuerKeyId = DomainId.random()
            val headKeyId = DomainId.random()
            val rootKey = openKey(rootId, rootKeyId, protection, expectedPubHex = null)
            val issuerKey = try {
                openKey(rootId, issuerKeyId, protection, expectedPubHex = null)
            } catch (t: Throwable) { rootKey.close(); throw t }
            val headKey = try {
                openKey(rootId, headKeyId, protection, expectedPubHex = null)
            } catch (t: Throwable) { issuerKey.close(); rootKey.close(); throw t }
            try {
                val rootPub = rootKey.uncompressedPublicPoint()
                val issuerPub = issuerKey.uncompressedPublicPoint()
                val headPub = headKey.uncompressedPublicPoint()
                val organizationId = DomainId.random()
                val companyId = DomainId.random()
                val installerId = DomainId.random()
                val issuerId = DomainId.random()
                val foundingActionId = DomainId.random()
                val headAuthorityId = DomainId.random()
                val headEnrollmentId = DomainId.random()
                val previewRootBody = SelfOwnedRootBodyV1(
                    rootId = rootId,
                    rootKeyId = rootKeyId,
                    organizationId = organizationId,
                    companyId = companyId,
                    installerId = installerId,
                    companyName = facts.company.companyName,
                    responsiblePersonName = facts.company.responsiblePersonName,
                    installerLogin = facts.company.installerLogin,
                    rootPublicKey = SelfOwnedOctetsV1(rootPub),
                    protection = protection,
                    bootstrapActionId = foundingActionId,
                )
                val previewRootBodyBytes = SelfOwnedInstallationWireV1.encodeRoot(previewRootBody)
                val previewRootMessage = try {
                    SelfOwnedInstallationWireV1.signingMessage(SelfOwnedDocumentRoleV1.ROOT_ANNOUNCEMENT, previewRootBodyBytes)
                } finally {
                    previewRootBodyBytes.fill(0)
                }
                val rootFingerprint = try {
                    sha256(previewRootMessage).value
                } finally {
                    previewRootMessage.fill(0)
                }
                val foundingBodyDigest = sha256(
                    "ukkera.ios.founding/v1|${rootId.value}|${organizationId.value}|${companyId.value}|${headAuthorityId.value}|${headEnrollmentId.value}".encodeToByteArray(),
                ).value
                val state = IosProvisionerPersistedStateV1(
                    rootId = rootId.value,
                    rootKeyId = rootKeyId.value,
                    organizationId = organizationId.value,
                    companyId = companyId.value,
                    installerId = installerId.value,
                    issuerId = issuerId.value,
                    issuerKeyId = issuerKeyId.value,
                    foundingActionId = foundingActionId.value,
                    headAuthorityId = headAuthorityId.value,
                    headEnrollmentId = headEnrollmentId.value,
                    headInstallationKeyId = headKeyId.value,
                    companyName = facts.company.companyName,
                    responsiblePersonName = facts.company.responsiblePersonName,
                    installerLogin = facts.company.installerLogin,
                    headName = facts.headName,
                    headLogin = facts.headLogin,
                    protection = protection.name,
                    rootPublicPointHex = IosP256LowS.bytesToHex(rootPub),
                    issuerPublicPointHex = IosP256LowS.bytesToHex(issuerPub),
                    headPublicPointHex = IosP256LowS.bytesToHex(headPub),
                    rootFingerprint = rootFingerprint,
                    foundingBodyDigestHex = foundingBodyDigest,
                    enrollmentRetained = false,
                    issuanceEnabled = true,
                    headEnabled = true,
                    policyIssuanceEnabled = true,
                    installationIssuanceEnabled = true,
                )
                writeStateLocked(state)
                LocalCompanyAuthorityResult.Value(toFoundingAction(state))
            } finally {
                headKey.close()
                issuerKey.close()
                rootKey.close()
            }
        } catch (entitlement: IosKeychainEntitlementUnavailableException) {
            throw entitlement
        } catch (refusal: IosSelfOwnedSigningKeyRefusalException) {
            LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, refusal.reason)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
        }
        }
    }

    override suspend fun completeNewCompanyAndHead(
        action: LocalCompanyFoundingAction,
        installerSecret: CharArray,
        headSecret: CharArray,
    ): LocalCompanyAuthorityResult<LocalCompanyAuthorityView> {
        val ownInstaller = installerSecret.copyOf()
        val ownHead = headSecret.copyOf()
        installerSecret.fill('\u0000')
        headSecret.fill('\u0000')
        try {
            return gate.withLock {
                laneSyncLock.withRecursiveLock {
                if (action.owner !== this) {
                    return@withRecursiveLock LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.ORIGINAL_TARGET_OWNER_REQUIRED)
                }
                val state = readStateLocked()
                    ?: return@withRecursiveLock LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.HEAD_ENROLLMENT_REQUIRED)
                if (state.foundingActionId != action.originalId.value || state.enrollmentRetained) {
                    return@withRecursiveLock LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.ORIGINAL_RESULT_REQUIRED)
                }
                val protection = SelfOwnedKeyProtectionV1.valueOf(state.protection)
                val rootKey = openKey(DomainId(state.rootId), DomainId(state.rootKeyId), protection, state.rootPublicPointHex)
                try {
                    val rootBody = SelfOwnedRootBodyV1(
                        rootId = DomainId(state.rootId),
                        rootKeyId = DomainId(state.rootKeyId),
                        organizationId = DomainId(state.organizationId),
                        companyId = DomainId(state.companyId),
                        installerId = DomainId(state.installerId),
                        companyName = state.companyName,
                        responsiblePersonName = state.responsiblePersonName,
                        installerLogin = state.installerLogin,
                        rootPublicKey = SelfOwnedOctetsV1(IosP256LowS.hexToBytes(state.rootPublicPointHex)),
                        protection = protection,
                        bootstrapActionId = DomainId(state.foundingActionId),
                    )
                    val rootBodyBytes = SelfOwnedInstallationWireV1.encodeRoot(rootBody)
                    val rootSigningMessage = SelfOwnedInstallationWireV1.signingMessage(
                        SelfOwnedDocumentRoleV1.ROOT_ANNOUNCEMENT,
                        rootBodyBytes,
                    )
                    val rootSig = try {
                        rootKey.signCanonicalLowSP1363(rootSigningMessage)
                    } finally {
                        rootSigningMessage.fill(0)
                    }
                    val rootDoc = SelfOwnedSignedDocumentV1(SelfOwnedDocumentRoleV1.ROOT_ANNOUNCEMENT, rootBodyBytes, rootSig)
                    val rootDocBytes = rootDoc.copyWireBytes()
                    val rootDocDigest = sha256(rootDocBytes).value

                    val delegationBody = SelfOwnedDelegationBodyV1(
                        rootId = DomainId(state.rootId),
                        rootDocumentDigest = rootDocDigest,
                        organizationId = DomainId(state.organizationId),
                        companyId = DomainId(state.companyId),
                        issuerId = DomainId(state.issuerId),
                        issuerKeyId = DomainId(state.issuerKeyId),
                        issuerPublicKey = SelfOwnedOctetsV1(IosP256LowS.hexToBytes(state.issuerPublicPointHex)),
                        installerId = DomainId(state.installerId),
                        installerRevision = 0L,
                        delegationRevision = 0L,
                        protection = protection,
                    )
                    val delBodyBytes = SelfOwnedInstallationWireV1.encodeDelegation(delegationBody)
                    val delSigningMessage = SelfOwnedInstallationWireV1.signingMessage(
                        SelfOwnedDocumentRoleV1.ISSUER_DELEGATION,
                        delBodyBytes,
                    )
                    val delSig = try {
                        rootKey.signCanonicalLowSP1363(delSigningMessage)
                    } finally {
                        delSigningMessage.fill(0)
                    }
                    val delDoc = SelfOwnedSignedDocumentV1(SelfOwnedDocumentRoleV1.ISSUER_DELEGATION, delBodyBytes, delSig)
                    val delDocBytes = delDoc.copyWireBytes()

                    val installerHash = IosSelfOwnedEnrollmentSource.hashSecret(pepperKey, pepperKeyId, ownInstaller)
                    val headHash = IosSelfOwnedEnrollmentSource.hashSecret(pepperKey, pepperKeyId, ownHead)

                    val updated = state.copy(
                        enrollmentRetained = true,
                        installerPassword = installerHash,
                        headPassword = headHash,
                        rootDocumentHex = IosP256LowS.bytesToHex(rootDocBytes),
                        delegationDocumentHex = IosP256LowS.bytesToHex(delDocBytes),
                    )
                    writeStateLocked(updated)
                    LocalCompanyAuthorityResult.Value(toAuthorityView(updated))
                } finally {
                    rootKey.close()
                }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            return LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
        } finally {
            ownInstaller.fill('\u0000')
            ownHead.fill('\u0000')
        }
    }

    override suspend fun prepareBranchWithEnrolledCompany(facts: SelfOwnedBranchFactsV1): LocalProvisionerPreparation = gate.withLock {
        laneSyncLock.withRecursiveLock {
        try {
            val state = readStateLocked()
                ?: return@withRecursiveLock LocalProvisionerPreparation.Unavailable(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
            if (!state.enrollmentRetained || !state.issuanceEnabled || issuanceDenied) {
                return@withRecursiveLock LocalProvisionerPreparation.Unavailable(SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN)
            }
            if (state.rootFingerprint != facts.enrolledRootFingerprint) {
                return@withRecursiveLock LocalProvisionerPreparation.Unavailable(SelfOwnedInstallationFailureV1.INVALID_APPLICATION)
            }
            if (state.branchActionId != null) {
                return@withRecursiveLock LocalProvisionerPreparation.Prepared(requireNotNull(toBranchPendingAction(state)))
            }
            val coords = SelfOwnedAllocationCoordinatesV1(
                allocationId = DomainId.random(),
                scope = BranchScope(DomainId(state.organizationId), DomainId(state.companyId), DomainId.random()),
                installationId = DomainId.random(),
                assignmentId = DomainId.random(),
                deviceId = DomainId.random(),
                storageInstanceId = DomainId.random(),
                storageKeyId = DomainId.random(),
                pepperKeyId = DomainId.random(),
                targetSigningKeyId = DomainId.random(),
                firstActorId = DomainId.random(),
            )
            val updated = state.copy(
                branchActionId = DomainId.random().value,
                branchName = facts.branchName,
                coordinatesIds = encodeIosAllocationCoordinates(coords),
            )
            writeStateLocked(updated)
            LocalProvisionerPreparation.Prepared(requireNotNull(toBranchPendingAction(updated)))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            LocalProvisionerPreparation.Unavailable(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
        }
    }

    override suspend fun issueOriginalPreparation(
        action: LocalProvisionerPendingAction,
        installerLogin: String,
        secret: CharArray,
    ): LocalProvisionerGrant {
        secret.fill('\u0000')
        return LocalProvisionerGrant.Unresolved(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
    }

    override suspend fun recoverOriginalPreparation(): LocalProvisionerGrant =
        LocalProvisionerGrant.Unresolved(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)

    override suspend fun issueOriginalNativePreparationIosV1(
        action: LocalProvisionerPendingAction,
        installerLogin: String,
        secret: CharArray,
    ): SelfOwnedIosPreparationResultV1 {
        val own = secret.copyOf()
        secret.fill('\u0000')
        try {
            return gate.withLock {
                laneSyncLock.withRecursiveLock {
                if (action.owner !== this || action.kind != LocalProvisionerActionKind.PREPARE_ORIGINAL_BRANCH) {
                    return@withRecursiveLock SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
                }
                val state = readStateLocked()
                    ?: return@withRecursiveLock SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
                if (!state.enrollmentRetained || !state.issuanceEnabled || issuanceDenied) {
                    return@withRecursiveLock SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN)
                }
                if (state.branchActionId != action.originalId.value || state.installerLogin != installerLogin) {
                    return@withRecursiveLock SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
                }
                val storedHash = state.installerPassword
                    ?: return@withRecursiveLock SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
                if (!IosSelfOwnedEnrollmentSource.verifyStoredPassword(pepperKey, pepperKeyId, storedHash, own)) {
                    return@withRecursiveLock SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
                }
                if (state.preparationDocumentHex != null) {
                    return@withRecursiveLock decodePacketLocked(state)
                }
                val rootDocBytes = IosP256LowS.hexToBytes(requireNotNull(state.rootDocumentHex))
                val delDocBytes = IosP256LowS.hexToBytes(requireNotNull(state.delegationDocumentHex))
                val rootDigest = sha256(rootDocBytes).value
                val delDigest = sha256(delDocBytes).value
                val coords = decodeIosAllocationCoordinates(requireNotNull(state.coordinatesIds))
                val nonce = ByteArray(SelfOwnedInstalledIdentityProfileV2.NONCE_BYTES)
                IosLocalAuthenticationEntropy.fill(nonce)
                val prep = SelfOwnedInstalledIdentityPreparationV2(
                    rootId = DomainId(state.rootId),
                    rootDocumentDigest = rootDigest,
                    issuerId = DomainId(state.issuerId),
                    delegationDigest = delDigest,
                    installerId = DomainId(state.installerId),
                    installerRevision = 0L,
                    delegationRevision = 0L,
                    coordinates = coords,
                    serial = 1L,
                    nonce = nonce,
                    target = targetBinding.target,
                    branchName = requireNotNull(state.branchName),
                )
                val signedBody = SelfOwnedInstalledIdentitySignedBodyV2(prep)
                val bodyBytes = signedBody.copyWireBytes()
                val protection = SelfOwnedKeyProtectionV1.valueOf(state.protection)
                val issuerKey = openKey(DomainId(state.rootId), DomainId(state.issuerKeyId), protection, state.issuerPublicPointHex)
                val signedPrep = try {
                    val sig = signIosCustodyDocumentP1363(issuerKey, SelfOwnedIosNativeProfileV1.BINDING_BODY_DOMAIN, bodyBytes)
                    SelfOwnedInstalledIdentitySignedDocumentV2(signedBody, sig)
                } finally {
                    bodyBytes.fill(0)
                    issuerKey.close()
                }
                val updated = state.copy(preparationDocumentHex = IosP256LowS.bytesToHex(signedPrep.copyWireBytes()))
                writeStateLocked(updated)
                decodePacketLocked(updated)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            return SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        } finally {
            own.fill('\u0000')
        }
    }

    override suspend fun recoverOriginalNativePreparationIosV1(): SelfOwnedIosPreparationResultV1 = gate.withLock {
        try {
            val state = readStateLocked()
                ?: return@withLock SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
            decodePacketLocked(state)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
    }

    private fun decodePacketLocked(state: IosProvisionerPersistedStateV1): SelfOwnedIosPreparationResultV1 {
        val rootHex = state.rootDocumentHex
            ?: return SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        val delHex = state.delegationDocumentHex
            ?: return SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        val prepHex = state.preparationDocumentHex
            ?: return SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        val coords = state.coordinatesIds?.let(::decodeIosAllocationCoordinates)
            ?: return SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        val rootDoc = SelfOwnedInstallationWireV1.decodeSigned(IosP256LowS.hexToBytes(rootHex))
            ?: return SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        val delDoc = SelfOwnedInstallationWireV1.decodeSigned(IosP256LowS.hexToBytes(delHex))
            ?: return SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        val prepDoc = when (val res = SelfOwnedInstalledIdentityWireV2.decodeSignedDocument(IosP256LowS.hexToBytes(prepHex))) {
            is SelfOwnedInstalledIdentityResultV2.Data -> res.value
            is SelfOwnedInstalledIdentityResultV2.Refused ->
                return SelfOwnedIosPreparationResultV1.Unavailable(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
        return SelfOwnedIosPreparationResultV1.Retained(
            SelfOwnedIosPreparationPacketV1(
                coordinates = coords,
                installedTarget = targetBinding,
                root = rootDoc,
                delegation = delDoc,
                preparation = prepDoc,
            ),
        )
    }

    override suspend fun withdrawNewIssuance(): LocalProvisionerWithdrawal = gate.withLock {
        issuanceDenied = true
        laneSyncLock.withRecursiveLock {
            try {
                val state = readStateLocked() ?: return@withRecursiveLock LocalProvisionerWithdrawal.Retained
                writeStateLocked(state.copy(issuanceEnabled = false))
                LocalProvisionerWithdrawal.Retained
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                LocalProvisionerWithdrawal.Unavailable(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
        }
    }

    override fun denyNewIssuance() { issuanceDenied = true }

    override suspend fun withdrawHeadIssuance(purpose: LocalCompanyHeadPurposeV1?): LocalCompanyAuthorityResult<Unit> = gate.withLock {
        if (purpose == null) headDenied = true
        laneSyncLock.withRecursiveLock {
            try {
                val state = readStateLocked()
                    ?: return@withRecursiveLock LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.HEAD_ENROLLMENT_REQUIRED)
                val policyEnabled = state.policyIssuanceEnabled && purpose != null && purpose != LocalCompanyHeadPurposeV1.POLICY_PUBLISH
                val installationEnabled = state.installationIssuanceEnabled && purpose != null && purpose != LocalCompanyHeadPurposeV1.FULL_D7_INSTALLATION_APPROVE
                val enabled = state.headEnabled && purpose != null
                if (state.headEnabled == enabled &&
                    state.policyIssuanceEnabled == policyEnabled &&
                    state.installationIssuanceEnabled == installationEnabled
                ) {
                    return@withRecursiveLock LocalCompanyAuthorityResult.Value(Unit)
                }
                val next = state.copy(
                    headEnabled = enabled,
                    headAccountRevision = state.headAccountRevision + (if (state.headEnabled != enabled) 1L else 0L),
                    policyIssuanceEnabled = policyEnabled,
                    headPolicyRevision = state.headPolicyRevision + (if (state.policyIssuanceEnabled != policyEnabled) 1L else 0L),
                    installationIssuanceEnabled = installationEnabled,
                    headInstallationRevision = state.headInstallationRevision + (if (state.installationIssuanceEnabled != installationEnabled) 1L else 0L),
                )
                writeStateLocked(next)
                LocalCompanyAuthorityResult.Value(Unit)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
            }
        }
    }

    override fun denyHeadIssuance() { headDenied = true }

    override suspend fun preparePolicyPublication(proposal: LocalCompanyPolicyProposal): LocalCompanyAuthorityResult<LocalCompanyPolicyAction> =
        LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)

    override suspend fun approvePolicyPublication(action: LocalCompanyPolicyAction, headLogin: String, secret: CharArray): LocalCompanyAuthorityResult<LocalCompanyPolicyPublication> {
        secret.fill('\u0000')
        return LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
    }

    override suspend fun recoverPolicyPublication(originalActionId: DomainId): LocalCompanyAuthorityResult<LocalCompanyPolicyPublication> =
        LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)

    override suspend fun prepareOriginalInstallationDefinition(proposal: OriginalInstallationProposal): LocalCompanyAuthorityResult<LocalCompanyInstallationAction> =
        LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)

    override suspend fun approveOriginalInstallationDefinition(action: LocalCompanyInstallationAction, headLogin: String, secret: CharArray): LocalCompanyAuthorityResult<LocalCompanyInstallationApproval> {
        secret.fill('\u0000')
        return LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
    }

    override suspend fun readOriginalInstallationAttempt(): LocalCompanyAuthorityResult<LocalCompanyInstallationApproval> =
        LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)

    override suspend fun acknowledgeOriginalInstallationReceipt(completion: OriginalInstallationCompletion): LocalCompanyAuthorityResult<LocalInstallationSignedAcknowledgementV2> =
        LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)

    override suspend fun retireOriginalInstallationAttempt(retirement: OriginalAttemptRetirement): LocalCompanyAuthorityResult<Unit> =
        LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)

    override suspend fun close() = withContext(NonCancellable) {
        gate.withLock {
            var firstError: Throwable? = null
            val performedClose = laneSyncLock.withRecursiveLock {
                if (closed) return@withRecursiveLock false
                fun step(block: () -> Unit) {
                    try { block() } catch (t: Throwable) {
                        val existing = firstError
                        if (existing == null) firstError = t else if (existing !== t) existing.addSuppressed(t)
                    }
                }
                closed = true
                step { pepperKey.close() }
                step { stateKey.close() }
                step { lease.close() }
                closeConfirmed = (firstError == null)
                true
            }
            if (!performedClose) return@withLock
            if (firstError == null) {
                onConfirmedClose(this@IosLocalProvisionerV1)
            } else {
                onUncertainClose()
                throw firstError!!
            }
        }
    }
}
