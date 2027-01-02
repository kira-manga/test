package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId

/*
 * Format-neutral company workflow custody. The four company workflows (employee enrollment,
 * employee policy activation, device pairing, device admission) keep ONE implementation of their
 * native/history logic and reach the company registry, the original root key and the named-head
 * ceremony only through [SelfOwnedCompanyCustody]:
 *
 * - [AndroidCompanyCustodyV1] delegates every call unchanged to the Android V1 registry, keys and
 *   installer authentication (same formats, files, AADs, ceremonies and signatures);
 * - [SelfOwnedDesktopCompanyCustodyV2] is the Windows/macOS custody over the V2 company container,
 *   the V2 ledgers ([SelfOwnedCompanyLedgersV2]) and [SelfOwnedDesktopCompanyHeadV2].
 *
 * The views below are DATA projections of the authenticated bootstrap/container; holding one
 * grants nothing. No V1 value is adapted into V2 custody or vice versa.
 */

internal class SelfOwnedCompanyRegistryView(
    val revision: Long,
    val root: SelfOwnedSignedDocumentV1,
    val installers: List<LocalProvisionerInstallerV1>,
)

/** Authenticated container projection; [source] is the exact V1 or V2 state it was read as. */
internal class SelfOwnedCompanyStateView private constructor(
    val head: LocalCompanyHeadAccountV1,
    val original: SelfOwnedCompanyRegistryView,
    internal val source: Any,
) {
    override fun toString(): String = "SelfOwnedCompanyStateView([REDACTED])"

    companion object {
        fun of(value: LocalCompanyAuthorityStateV1): SelfOwnedCompanyStateView = SelfOwnedCompanyStateView(value.head,
            SelfOwnedCompanyRegistryView(value.original.revision, value.original.root, value.original.installers), value)
        fun of(value: LocalCompanyAuthorityStateV2): SelfOwnedCompanyStateView = SelfOwnedCompanyStateView(value.head,
            SelfOwnedCompanyRegistryView(value.original.revision, value.original.root, value.original.installers), value)
    }
}

/** Invocation-local head approval of exactly one workflow action; never a session. */
internal sealed class SelfOwnedCompanyHeadApproval : NativeBusinessPublicationApproval {
    abstract override val accountRevision: Long
    abstract override val credentialRevision: Long
    abstract val retainedRevision: Long
    abstract override val boot: Int
    abstract override val expires: Long
    override fun toString(): String = "SelfOwnedCompanyHeadApproval([REDACTED])"

    class EnrollmentV1(internal val value: AndroidLocalInstallerAuthentication.EmployeeEnrollmentHeadApproval) : SelfOwnedCompanyHeadApproval() {
        override val accountRevision get() = value.accountRevision
        override val credentialRevision get() = value.credentialRevision
        override val retainedRevision get() = value.retainedRevision
        override val boot get() = value.boot
        override val expires get() = value.expires
    }
    class PolicyV1(internal val value: AndroidLocalInstallerAuthentication.EmployeePolicyActivationHeadApproval) : SelfOwnedCompanyHeadApproval() {
        override val accountRevision get() = value.accountRevision
        override val credentialRevision get() = value.credentialRevision
        override val retainedRevision get() = value.retainedRevision
        override val boot get() = value.boot
        override val expires get() = value.expires
    }
    class PairingV1(internal val value: AndroidLocalInstallerAuthentication.DevicePairingHeadApproval) : SelfOwnedCompanyHeadApproval() {
        override val accountRevision get() = value.accountRevision
        override val credentialRevision get() = value.credentialRevision
        override val retainedRevision get() = value.retainedRevision
        override val boot get() = value.boot
        override val expires get() = value.expires
    }
    class BusinessV1(internal val value: AndroidLocalInstallerAuthentication.BusinessPublicationHeadApproval) : SelfOwnedCompanyHeadApproval() {
        override val accountRevision get() = value.accountRevision
        override val credentialRevision get() = value.credentialRevision
        override val retainedRevision get() = value.retainedRevision
        override val boot get() = value.boot
        override val expires get() = value.expires
    }
    class DesktopV2(internal val value: SelfOwnedDesktopCompanyHeadV2.Approval) : SelfOwnedCompanyHeadApproval() {
        override val accountRevision get() = value.accountRevision
        override val credentialRevision get() = value.credentialRevision
        override val retainedRevision get() = value.retainedRevision
        override val boot get() = value.boot.ordinal
        override val expires get() = value.expires
    }
    class DesktopPairingV2(internal val value: SelfOwnedDesktopCompanyHeadV2.PairingApproval,
        internal val body: NativeDevicePairingBodyV1, internal val possession: SelfOwnedOctetsV1,
        internal val consent: NativeDevicePairingConsentV1) : SelfOwnedCompanyHeadApproval() {
        override val accountRevision get() = value.accountRevision
        override val credentialRevision get() = value.credentialRevision
        override val retainedRevision get() = value.retainedRevision
        override val boot get() = value.boot.ordinal
        override val expires get() = value.expires
    }
}

internal interface SelfOwnedCompanyCustody {
    val format: SelfOwnedOriginalFormat
    fun <T> withOperationVerificationScope(block: () -> T): T = block()
    fun businessPublicationsFileStamp(): Any? = null
    fun assertContinuity()
    /** Retained company bootstrap, or null (the caller refuses HEAD_ENROLLMENT_REQUIRED). */
    fun companyOriginal(): SelfOwnedCompanyBootstrapView?
    /** Authenticated current container, or null when absent. */
    fun companyState(): SelfOwnedCompanyStateView?
    /** Fingerprint of the actual original root key body. */
    fun rootFingerprint(): String
    /** Authenticated original native business ledger; absence grants no publication authority. */
    fun readBusinessPublications(): NativeCompanyBusinessPublicationStateV1?

    fun retainBusinessPublications(next: NativeCompanyBusinessPublicationStateV1): NativeCompanyBusinessPublicationStateV1
    fun readOriginalSerialCustody(): OriginalLocalSerialCustodyReferenceV1
    fun recoverOriginalSerialCustody(id: DomainId): OriginalLocalSerialCustodyReferenceV1
    fun authenticateBusinessPublication(id: DomainId, digest: PayloadDigest, login: String, secret: CharArray,
        deadline: Long): SelfOwnedCompanyHeadApproval
    fun requireBusinessPublicationStillCurrent(approval: SelfOwnedCompanyHeadApproval, state: SelfOwnedCompanyStateView,
        id: DomainId, digest: PayloadDigest)
    fun signBusinessPublicationEndorsement(record: NativeCompanyBusinessPublicationRecordV1, approval: SelfOwnedCompanyHeadApproval): ByteArray
    fun verifyBusinessPublication(record: NativeCompanyBusinessPublicationRecordV1)
    fun readCatalogBatches(): NativeCatalogBatchStateV1? = null
    fun retainCatalogBatches(next: NativeCatalogBatchStateV1): NativeCatalogBatchStateV1 =
        selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
    fun signCatalogBatchEndorsement(record: NativeCatalogBatchRecordV1, approval: SelfOwnedCompanyHeadApproval): ByteArray =
        selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
    fun verifyCatalogBatch(record: NativeCatalogBatchRecordV1): Unit =
        selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)

    fun readEmployeeEnrollments(): NativeEmployeeEnrollmentStateV1?
    fun retainEmployeeEnrollments(next: NativeEmployeeEnrollmentStateV1): NativeEmployeeEnrollmentStateV1
    fun readEmployeePolicyActivations(): NativeEmployeePolicyActivationStateV1?
    fun retainEmployeePolicyActivations(next: NativeEmployeePolicyActivationStateV1): NativeEmployeePolicyActivationStateV1
    fun readDevicePairings(): NativeDevicePairingStateV1?
    fun retainDevicePairings(next: NativeDevicePairingStateV1): NativeDevicePairingStateV1
    fun devicePairingReservedIdentityIds(): Set<DomainId>
    fun readDeviceAdmissions(): NativeDeviceAdmissionStateV1?
    fun readDevicePairingsAndAdmissions(): Pair<NativeDevicePairingStateV1?, NativeDeviceAdmissionStateV1?> =
        readDevicePairings() to readDeviceAdmissions()
    fun retainDeviceAdmissions(next: NativeDeviceAdmissionStateV1): NativeDeviceAdmissionStateV1
    fun deviceAdmissionReservedIdentityIds(): Set<DomainId>

    fun authenticateEmployeeEnrollment(originalActionId: DomainId, actionDigest: PayloadDigest, login: String,
        secret: CharArray, actionDeadline: Long): SelfOwnedCompanyHeadApproval
    fun requireEmployeeEnrollmentStillCurrent(approval: SelfOwnedCompanyHeadApproval, state: SelfOwnedCompanyStateView,
        originalActionId: DomainId, actionDigest: PayloadDigest)
    fun signEmployeeEnrollmentEndorsement(record: NativeEmployeeEnrollmentRecordV1, approval: SelfOwnedCompanyHeadApproval): ByteArray
    fun verifyEmployeeEnrollment(record: NativeEmployeeEnrollmentRecordV1)

    fun authenticateEmployeePolicyActivation(originalActionId: DomainId, actionDigest: PayloadDigest, login: String,
        secret: CharArray, actionDeadline: Long): SelfOwnedCompanyHeadApproval
    fun requireEmployeePolicyActivationStillCurrent(approval: SelfOwnedCompanyHeadApproval, state: SelfOwnedCompanyStateView,
        originalActionId: DomainId, actionDigest: PayloadDigest)
    fun signEmployeePolicyActivationEndorsement(record: NativeEmployeePolicyActivationRecordV1,
        approval: SelfOwnedCompanyHeadApproval): ByteArray
    fun verifyEmployeePolicyActivation(record: NativeEmployeePolicyActivationRecordV1)

    fun authenticateDevicePairing(record: NativeDevicePairingRecordV1, login: String, secret: CharArray): SelfOwnedCompanyHeadApproval
    fun requireDevicePairingStillCurrent(approval: SelfOwnedCompanyHeadApproval, state: SelfOwnedCompanyStateView,
        record: NativeDevicePairingRecordV1)
    fun requireDevicePairingKnownUnsigned(record: NativeDevicePairingRecordV1): SelfOwnedCompanyStateView
    fun signDevicePairingEndorsement(record: NativeDevicePairingRecordV1, approval: SelfOwnedCompanyHeadApproval,
        actualPairingsOwner: AndroidLocalCompanyDevicePairings,
        preReadCompany: SelfOwnedCompanyStateView? = null,
        preReadLedger: NativeDevicePairingStateV1? = null,
        preReadSnapshot: OriginalNativeHistorySnapshot? = null): ByteArray
    fun verifyDevicePairing(record: NativeDevicePairingRecordV1, preReadCompany: SelfOwnedCompanyStateView? = null)
    fun signUnsignedDevicePairingDisposition(record: NativeDevicePairingRecordV1,
        actualPairingsOwner: AndroidLocalCompanyDevicePairings): ByteArray
    fun verifyUnsignedDevicePairingDisposition(record: NativeDevicePairingRecordV1)
}

/** Exact Android V1 delegation: every call is the pre-existing registry/keys/authentication call. */
internal class AndroidCompanyCustodyV1(
    internal val registry: LocalProvisionerRegistryStore,
    internal val keys: LocalProvisionerNativeKeys,
    internal val authentication: AndroidLocalInstallerAuthentication,
) : SelfOwnedCompanyCustody {
    override val format: SelfOwnedOriginalFormat get() = SelfOwnedOriginalFormat.V1
    override fun <T> withOperationVerificationScope(block: () -> T): T = keys.withOperationVerificationScope(block)
    override fun businessPublicationsFileStamp(): Any? = registry.businessPublicationsFileStamp()
    override fun assertContinuity() = registry.assertContinuity()
    override fun companyOriginal(): SelfOwnedCompanyBootstrapView? = registry.companyBootstrapRecord()?.let { SelfOwnedCompanyBootstrapView.of(it) }
    override fun companyState(): SelfOwnedCompanyStateView? = registry.readCompanyState(keys)?.let { SelfOwnedCompanyStateView.of(it) }
    override fun rootFingerprint(): String = AndroidP256Primitives.rootFingerprint(keys.rootBody())
    override fun readBusinessPublications(): NativeCompanyBusinessPublicationStateV1? = registry.readBusinessPublications(keys)

    override fun retainBusinessPublications(next: NativeCompanyBusinessPublicationStateV1) = registry.retainBusinessPublications(next, keys)
    override fun readOriginalSerialCustody() = registry.readOriginalSerialCustody(keys)
    override fun recoverOriginalSerialCustody(id: DomainId) = registry.recoverOriginalSerialCustody(id, keys)
    override fun authenticateBusinessPublication(id: DomainId, digest: PayloadDigest, login: String, secret: CharArray,
        deadline: Long): SelfOwnedCompanyHeadApproval = SelfOwnedCompanyHeadApproval.BusinessV1(
        authentication.authenticateBusinessPublicationAction(id, digest, login, secret, deadline))
    override fun requireBusinessPublicationStillCurrent(approval: SelfOwnedCompanyHeadApproval, state: SelfOwnedCompanyStateView,
        id: DomainId, digest: PayloadDigest) = authentication.requireBusinessPublicationStillCurrent(business(approval), v1(state), id, digest)
    override fun signBusinessPublicationEndorsement(record: NativeCompanyBusinessPublicationRecordV1, approval: SelfOwnedCompanyHeadApproval) =
        keys.signBusinessPublicationEndorsement(record, business(approval))
    override fun verifyBusinessPublication(record: NativeCompanyBusinessPublicationRecordV1) = keys.verifyBusinessPublication(record)

    override fun readEmployeeEnrollments() = registry.readEmployeeEnrollments(keys)
    override fun retainEmployeeEnrollments(next: NativeEmployeeEnrollmentStateV1) = registry.retainEmployeeEnrollments(next, keys)
    override fun readEmployeePolicyActivations() = registry.readEmployeePolicyActivations(keys)
    override fun retainEmployeePolicyActivations(next: NativeEmployeePolicyActivationStateV1) = registry.retainEmployeePolicyActivations(next, keys)
    override fun readDevicePairings() = registry.readDevicePairings(keys)
    override fun retainDevicePairings(next: NativeDevicePairingStateV1) = registry.retainDevicePairings(next, keys)
    override fun devicePairingReservedIdentityIds() = registry.devicePairingReservedIdentityIds(keys)
    override fun readDeviceAdmissions() = registry.readDeviceAdmissions(keys)
    override fun readDevicePairingsAndAdmissions() = registry.readDevicePairingsAndAdmissions(keys)
    override fun retainDeviceAdmissions(next: NativeDeviceAdmissionStateV1) = registry.retainDeviceAdmissions(next, keys)
    override fun deviceAdmissionReservedIdentityIds() = registry.deviceAdmissionReservedIdentityIds(keys)

    override fun authenticateEmployeeEnrollment(originalActionId: DomainId, actionDigest: PayloadDigest, login: String,
        secret: CharArray, actionDeadline: Long): SelfOwnedCompanyHeadApproval = SelfOwnedCompanyHeadApproval.EnrollmentV1(
        authentication.authenticateEmployeeEnrollmentAction(originalActionId, actionDigest, login, secret, actionDeadline))
    override fun requireEmployeeEnrollmentStillCurrent(approval: SelfOwnedCompanyHeadApproval, state: SelfOwnedCompanyStateView,
        originalActionId: DomainId, actionDigest: PayloadDigest) =
        authentication.requireEmployeeEnrollmentStillCurrent(enrollment(approval), v1(state), originalActionId, actionDigest)
    override fun signEmployeeEnrollmentEndorsement(record: NativeEmployeeEnrollmentRecordV1, approval: SelfOwnedCompanyHeadApproval) =
        keys.signEmployeeEnrollmentEndorsement(record, enrollment(approval))
    override fun verifyEmployeeEnrollment(record: NativeEmployeeEnrollmentRecordV1) = keys.verifyEmployeeEnrollment(record)

    override fun authenticateEmployeePolicyActivation(originalActionId: DomainId, actionDigest: PayloadDigest, login: String,
        secret: CharArray, actionDeadline: Long): SelfOwnedCompanyHeadApproval = SelfOwnedCompanyHeadApproval.PolicyV1(
        authentication.authenticateEmployeePolicyActivationAction(originalActionId, actionDigest, login, secret, actionDeadline))
    override fun requireEmployeePolicyActivationStillCurrent(approval: SelfOwnedCompanyHeadApproval, state: SelfOwnedCompanyStateView,
        originalActionId: DomainId, actionDigest: PayloadDigest) =
        authentication.requireEmployeePolicyActivationStillCurrent(policy(approval), v1(state), originalActionId, actionDigest)
    override fun signEmployeePolicyActivationEndorsement(record: NativeEmployeePolicyActivationRecordV1,
        approval: SelfOwnedCompanyHeadApproval) = keys.signEmployeePolicyActivationEndorsement(record, policy(approval))
    override fun verifyEmployeePolicyActivation(record: NativeEmployeePolicyActivationRecordV1) = keys.verifyEmployeePolicyActivation(record)

    override fun authenticateDevicePairing(record: NativeDevicePairingRecordV1, login: String, secret: CharArray): SelfOwnedCompanyHeadApproval =
        SelfOwnedCompanyHeadApproval.PairingV1(authentication.authenticateDevicePairingAction(record, login, secret))
    override fun requireDevicePairingStillCurrent(approval: SelfOwnedCompanyHeadApproval, state: SelfOwnedCompanyStateView,
        record: NativeDevicePairingRecordV1) = authentication.requireDevicePairingStillCurrent(pairing(approval), v1(state), record)
    override fun requireDevicePairingKnownUnsigned(record: NativeDevicePairingRecordV1): SelfOwnedCompanyStateView =
        SelfOwnedCompanyStateView.of(authentication.requireDevicePairingKnownUnsigned(record))
    override fun signDevicePairingEndorsement(record: NativeDevicePairingRecordV1, approval: SelfOwnedCompanyHeadApproval,
        actualPairingsOwner: AndroidLocalCompanyDevicePairings,
        preReadCompany: SelfOwnedCompanyStateView?,
        preReadLedger: NativeDevicePairingStateV1?,
        preReadSnapshot: OriginalNativeHistorySnapshot?) =
        keys.signDevicePairingEndorsement(record, pairing(approval), actualPairingsOwner,
            preReadCompany?.let(::v1), preReadLedger, preReadSnapshot)
    override fun verifyDevicePairing(record: NativeDevicePairingRecordV1, preReadCompany: SelfOwnedCompanyStateView?) =
        keys.verifyDevicePairing(record, preReadCompany?.let(::v1))
    override fun signUnsignedDevicePairingDisposition(record: NativeDevicePairingRecordV1,
        actualPairingsOwner: AndroidLocalCompanyDevicePairings) = keys.signUnsignedDevicePairingDisposition(record, actualPairingsOwner)
    override fun verifyUnsignedDevicePairingDisposition(record: NativeDevicePairingRecordV1) = keys.verifyUnsignedDevicePairingDisposition(record)

    private fun v1(state: SelfOwnedCompanyStateView): LocalCompanyAuthorityStateV1 =
        state.source as? LocalCompanyAuthorityStateV1 ?: selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
    private fun business(approval: SelfOwnedCompanyHeadApproval) =
        (approval as? SelfOwnedCompanyHeadApproval.BusinessV1)?.value ?: selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
    private fun enrollment(approval: SelfOwnedCompanyHeadApproval) =
        (approval as? SelfOwnedCompanyHeadApproval.EnrollmentV1)?.value ?: selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
    private fun policy(approval: SelfOwnedCompanyHeadApproval) =
        (approval as? SelfOwnedCompanyHeadApproval.PolicyV1)?.value ?: selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
    private fun pairing(approval: SelfOwnedCompanyHeadApproval) =
        (approval as? SelfOwnedCompanyHeadApproval.PairingV1)?.value ?: selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
}

/**
 * Shared independent registry/root/head/proof join for device-pairing head consent used by both
 * Android V1 ([AndroidLocalInstallerAuthentication]) and Desktop V2 ([SelfOwnedDesktopCompanyCustodyV2]).
 */
internal fun verifyDevicePairingConsentCore(
    record: NativeDevicePairingRecordV1,
    state: SelfOwnedCompanyStateView,
    environment: SelfOwnedOriginalEnvironment,
    work: AndroidOwnedInstallationWork,
    requireIssuance: () -> Unit,
    readDevicePairings: () -> NativeDevicePairingStateV1?,
    companyOriginal: () -> SelfOwnedCompanyBootstrapView?,
    rootFingerprint: () -> String,
) {
    environment.requireCurrent(); work.requireActive(); requireIssuance()
    if (record.phase !in setOf(
            LocalDevicePairingPhase.HEAD_CONSENT_INTENT,
            LocalDevicePairingPhase.SIGNING_INTENT,
            LocalDevicePairingPhase.APPROVED,
        )
    ) selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
    val retained = readDevicePairings()?.records?.singleOrNull { it.body.originalActionId == record.body.originalActionId }
        ?: selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
    if (retained != record) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
    val original = companyOriginal() ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
    val origin = record.body.origin
    val prepared = record.body.preparedHead
    val consent = record.consent ?: selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
    val account = state.head
    val rootBytes = state.original.root.copyWireBytes()
    val rootDigest = try { sha256(rootBytes) } finally { rootBytes.fill(0) }
    val action = NativeDevicePairingWireV1.actionMessage(record)
    val digest = try { sha256(action) } finally { action.fill(0) }
    if (origin.rootId != original.original.rootId ||
        origin.rootKeyId != original.original.key(SelfOwnedNativeKeyRoleV1.ROOT).keyId ||
        origin.rootDocumentDigest != rootDigest ||
        origin.foundingActionId != original.original.actionId ||
        origin.headAuthorityId != original.headAuthorityId ||
        origin.headEnrollmentId != original.headEnrollmentId ||
        origin.rootFingerprint != rootFingerprint() ||
        consent.actionDigest != digest ||
        !account.enabled ||
        account.headAuthorityId != origin.headAuthorityId ||
        account.headEnrollmentId != origin.headEnrollmentId ||
        account.accountRevision != prepared.accountRevision ||
        account.credentialRevision != prepared.credentialRevision ||
        account.name != prepared.headName ||
        account.login != prepared.headLogin ||
        account.accountRevision != consent.accountRevision ||
        account.credentialRevision != consent.credentialRevision ||
        state.original.revision < consent.retainedRevision ||
        environment.bootCount != prepared.osBootCount ||
        environment.bootCount != consent.osBootCount ||
        work.clock() < consent.observation.moment.elapsedMillis ||
        work.clock() >= consent.deadlineElapsedMillis
    ) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
    val proofBytes = (record.possession ?: selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)).copyBytes()
    val proof = try { LocalDevicePairingPossession.decode(proofBytes) } finally { proofBytes.fill(0) }
    val challenge = LocalDevicePairingChallenge.fromNative(record.body)
    val message = NativeDevicePairingWireV1.possessionMessage(challenge)
    val point = record.body.requested().target.copyPublicPoint()
    val signature = proof.copySignature()
    try {
        if (!JvmP256Primitives.verify(point, message, signature)) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
        }
    } finally {
        message.fill(0); point.fill(0); signature.fill(0)
    }
}

/**
 * Shared independent original/head/ledger join for explicit unsigned device-pairing disposition
 * used by both Android V1 and Desktop V2.
 */
internal fun verifyDevicePairingKnownUnsignedCore(
    record: NativeDevicePairingRecordV1,
    environment: SelfOwnedOriginalEnvironment,
    work: AndroidOwnedInstallationWork,
    requireIssuance: () -> Unit,
    readDevicePairings: () -> NativeDevicePairingStateV1?,
    companyOriginal: () -> SelfOwnedCompanyBootstrapView?,
    companyState: () -> SelfOwnedCompanyStateView?,
    rootFingerprint: () -> String,
): SelfOwnedCompanyStateView {
    environment.requireCurrent(); work.requireActive(); requireIssuance()
    if (record.phase !in setOf(
            LocalDevicePairingPhase.PREPARED,
            LocalDevicePairingPhase.TARGET_PROVED,
            LocalDevicePairingPhase.HEAD_CONSENT_INTENT,
            LocalDevicePairingPhase.UNSIGNED_RETIREMENT_SIGNING_INTENT,
        ) || record.approvedHead != null || record.rootEndorsement.size != 0 || record.retirementEndorsement.size != 0
    ) selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
    val retained = readDevicePairings()?.records?.singleOrNull { it.body.originalActionId == record.body.originalActionId }
        ?: selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
    if (retained != record) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
    val original = companyOriginal() ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
    val state = companyState() ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
    val account = state.head
    val origin = record.body.origin
    if (account.reservationId != null || state.original.installers.any { it.reservationId != null }) {
        selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
    }
    val root = state.original.root.copyWireBytes()
    val digest = try { sha256(root) } finally { root.fill(0) }
    if (origin.rootId != original.original.rootId ||
        origin.rootKeyId != original.original.key(SelfOwnedNativeKeyRoleV1.ROOT).keyId ||
        origin.rootDocumentDigest != digest ||
        origin.foundingActionId != original.original.actionId ||
        origin.headAuthorityId != original.headAuthorityId ||
        origin.headEnrollmentId != original.headEnrollmentId ||
        account.headAuthorityId != origin.headAuthorityId ||
        account.headEnrollmentId != origin.headEnrollmentId ||
        origin.rootFingerprint != rootFingerprint()
    ) selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
    record.unsignedDisposition?.let {
        if (it.retainedRevision > state.original.revision ||
            it.accountRevision != account.accountRevision ||
            it.credentialRevision != account.credentialRevision ||
            it.osBootCount != environment.bootCount
        ) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
    }
    return state
}
