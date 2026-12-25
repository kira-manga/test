package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.delay
import kotlin.time.TimeSource

/**
 * Employee enrollment, employee policy activation, device pairing, device admission & readmission
 * frame/custody workflows, and local authenticated peer resolution for
 * [AndroidSelfOwnedInstallationLifetime].
 */
internal class SelfOwnedEmployeeAndDeviceCustodyDelegate :
    SelfOwnedEmployeeEnrollmentsOwner,
    NativeLocalEmployeeEnrollmentController,
    SelfOwnedEmployeeProvisioningOwner,
    SelfOwnedEmployeePolicyActivationsOwner,
    NativeLocalEmployeePolicyActivationController,
    SelfOwnedEmployeePolicyActivationFrameOwner,
    NativeLocalDevicePairingController,
    NativeLocalDeviceAdmissionController,
    SelfOwnedDeviceAdmissionFrameOwner,
    SelfOwnedDeviceReadmissionPairingOwnerV1 {
    private lateinit var owner: AndroidSelfOwnedInstallationLifetime

    internal fun attach(lifetime: AndroidSelfOwnedInstallationLifetime) {
        check(!::owner.isInitialized)
        owner = lifetime
    }

    internal var employeeEnrollmentsNative: AndroidLocalCompanyEmployeeEnrollments? = null
    private var employeeEnrollments: LocalCompanyEmployeeEnrollments? = null
    internal var employeePolicyActivationsNative: AndroidLocalCompanyEmployeePolicyActivations? = null
    private var employeePolicyActivations: LocalCompanyEmployeePolicyActivations? = null
    private var devicePairingsNative: AndroidLocalCompanyDevicePairings? = null
    private var devicePairings: LocalCompanyDevicePairings? = null
    internal var deviceAdmissionsNative: AndroidLocalCompanyDeviceAdmissions? = null

    internal suspend fun originalLocalPeer(): LocalAuthenticatedPeer = owner.historyOperation {
        owner.originalPeer?.let {
            check(it.isCurrent())
            return@historyOperation it
        }
        val record = requireNotNull(owner.historyAnchor).snapshotOriginal().record
        val admission = checkNotNull(record.definition).definition.masterAdmission
        val c = record.allocation.coordinates
        val keyId = c.targetSigningKeyId.value
        val fingerprint = owner.materialAtOpen.targetSigningFingerprint
        check(
            admission.deviceId == c.deviceId && admission.scope == c.scope && admission.admitted &&
                (admission.publicKeyIdentifier == null || admission.publicKeyIdentifier == keyId) &&
                (admission.publicFingerprint == null || admission.publicFingerprint == fingerprint),
        )
        LocalAuthenticatedPeer(AndroidP256Primitives.newId(), c.scope, c.deviceId, keyId, fingerprint) {
            !owner.dataUseDeniedNoIo()
        }.also { owner.originalPeer = it }
    }

    private suspend fun <T> businessOp(
        operational: Boolean,
        newIssuance: Boolean = false,
        secret: CharArray? = null,
        body: (CharArray?) -> T,
    ): LocalCompanyAuthorityResult<T> =
        owner.businessPublicationsDelegate.businessOperation(operational, newIssuance, secret, body = body)

    internal fun sameEmployeeEnrollmentsNative(): AndroidLocalCompanyEmployeeEnrollments {
        employeeEnrollmentsNative?.let { return it }
        return AndroidLocalCompanyEmployeeEnrollments(
            owner,
            requireNotNull(owner.environment),
            owner.companyAuthority.sameWorkflowCustodyNative(),
            owner.work,
            requireNotNull(owner.historyAnchor),
            owner.companyIssuance,
        ).also { employeeEnrollmentsNative = it }
    }

    override suspend fun readOriginalEmployeeEnrollments(): LocalCompanyAuthorityResult<LocalCompanyEmployeeEnrollments> =
        businessOp(operational = true) {
            sameEmployeeEnrollmentsNative().retained()
            employeeEnrollments ?: LocalCompanyEmployeeEnrollments(owner, NativeLocalEmployeeProvisioningAuthority(owner))
                .also { employeeEnrollments = it }
        }

    override suspend fun prepareEmployee(
        requested: LocalEmployeeEnrollmentDefinition,
        original: OriginalNativeHistorySnapshot,
    ): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAction> = businessOp(operational = true, newIssuance = true) {
        sameEmployeeEnrollmentsNative().prepare(requested, original)
    }

    override suspend fun approveEmployee(
        action: LocalEmployeeEnrollmentAction,
        login: String,
        secret: CharArray,
    ): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAuthorityReceipt> {
        try {
            return businessOp(operational = true, newIssuance = true, secret = secret) { owned ->
                sameEmployeeEnrollmentsNative().approve(action, login, requireNotNull(owned))
            }
        } finally {
            secret.fill('\u0000')
        }
    }

    override suspend fun reviewEmployee(id: DomainId): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAction> =
        businessOp(operational = true, newIssuance = true) { sameEmployeeEnrollmentsNative().review(id) }

    override suspend fun recoverEmployeeApproval(id: DomainId): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAuthorityReceipt> =
        businessOp(operational = true, newIssuance = true) { sameEmployeeEnrollmentsNative().recoverApproval(id) }

    override suspend fun recoverEmployeeConnection(id: DomainId): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAuthorityReceipt> =
        businessOp(operational = true) { sameEmployeeEnrollmentsNative().recoverConnection(id) }

    override suspend fun retainedEmployees(): LocalCompanyAuthorityResult<List<LocalEmployeeEnrollmentReference>> =
        businessOp(operational = true) { sameEmployeeEnrollmentsNative().retained() }

    override suspend fun originalDefinition(
        requestId: DomainId,
        login: LocalLoginIdentifier,
    ): LocalEmployeeEnrollmentDefinition? = employeeOperation {
        sameEmployeeEnrollmentsNative().originalDefinition(requestId, login)
    }

    override suspend fun beginDispatch(request: LocalProvisioningRequest): NativeLocalEmployeeEnrollmentDispatch = employeeOperation {
        sameEmployeeEnrollmentsNative().beginDispatch(request)
    }

    override suspend fun authorizeEffect(
        dispatch: NativeLocalEmployeeEnrollmentDispatch,
        request: LocalProvisioningRequest,
    ): NativeLocalEmployeeProvisioningPermit? = employeeOperation {
        sameEmployeeEnrollmentsNative().authorizeEffect(dispatch, request)
    }

    override suspend fun lookupReceipt(request: LocalProvisioningRequest): LocalProvisioningReceiptPermit? = employeeOperation {
        sameEmployeeEnrollmentsNative().lookupReceipt(request)
    }

    override fun effectPermitCurrent(permit: NativeLocalEmployeeProvisioningPermit): Boolean =
        employeeEnrollmentsNative?.effectPermitCurrent(permit) == true

    override fun ownCommitCurrent(permit: NativeLocalEmployeeProvisioningPermit): Boolean =
        employeeEnrollmentsNative?.ownCommitCurrent(permit) == true

    override fun receiptPermitCurrent(permit: LocalProvisioningReceiptPermit): Boolean =
        employeeEnrollmentsNative?.receiptCurrent(permit) == true

    override suspend fun finishKnownNoEffect(dispatch: NativeLocalEmployeeEnrollmentDispatch): Boolean = employeeOperation {
        check(owner.roomAndRecovery.roomFrame == null)
        sameEmployeeEnrollmentsNative().finishKnownNoEffect(dispatch)
    }

    override suspend fun acquireConsumedEmployee(requestId: DomainId): NativeEmployeeClientCustody = employeeOperation {
        sameEmployeeEnrollmentsNative().acquireConsumedEmployee(requestId)
    }

    override fun custodyCurrent(custody: NativeEmployeeClientCustody): Boolean =
        employeeEnrollmentsNative?.custodyCurrent(custody) == true

    override suspend fun acquireJournalAction(
        custody: NativeEmployeeClientCustody,
        action: NativeEmployeeClientJournalAction,
    ): NativeEmployeeJournalAllocation = employeeOperation {
        sameEmployeeEnrollmentsNative().acquireJournalAction(custody, action)
    }

    override fun journalAllocationCurrent(allocation: NativeEmployeeJournalAllocation): Boolean =
        employeeEnrollmentsNative?.allocationCurrent(allocation) == true

    override suspend fun claimJournalOpen(allocation: NativeEmployeeJournalAllocation) {
        val started = TimeSource.Monotonic.markNow()
        while (true) {
            try {
                employeeOperation { sameEmployeeEnrollmentsNative().claimJournalOpen(allocation) }
                return
            } catch (unavailable: NativeHistoryUnavailable) {
                // An occupied owner has not run this one-shot claim. Wait only for that
                // contention. Never time out or retry an invocation that was dispatched.
                if (unavailable.reason != SelfOwnedInstallationFailureV1.BUSY ||
                    started.elapsedNow().inWholeMilliseconds >= 1_000L ||
                    journalOpenClaimed(allocation)
                ) {
                    throw unavailable
                }
                delay(20L)
            }
        }
    }

    override fun journalOpenClaimed(allocation: NativeEmployeeJournalAllocation): Boolean =
        employeeEnrollmentsNative?.journalOpenClaimed(allocation) == true

    private suspend fun <T> employeeOperation(body: () -> T): T = owner.historyOperation {
        val room = owner.roomAndRecovery
        check(owner.originalPeer?.isCurrent() == true && room.roomDriver != null && room.roomFrame == null)
        body()
    }

    override suspend fun bindEmployeeProvisioningFrame(
        native: SelfOwnedNativeRoomFrame,
        permit: NativeLocalEmployeeProvisioningPermit,
    ): NativeEmployeeProvisioningFrame = owner.historyOperation {
        val room = owner.roomAndRecovery
        room.requireNotRetailCashierPreview()
        check(room.roomFrame === native && native.ownerIdentity === owner.ownerToken && owner.originalPeer?.isCurrent() == true)
        requireNotNull(room.roomDriver).requireAttached(native)
        sameEmployeeEnrollmentsNative().bindFrame(native, permit)
    }

    override suspend fun retainEmployeePreparedEffect(
        frame: NativeEmployeeProvisioningFrame,
        intent: NativeHistoryOriginalIntentV2,
        evidence: LocalEmployeeEnrollmentEffectEvidence,
    ): Unit = owner.historyOperation {
        val room = owner.roomAndRecovery
        check(room.roomFrame === frame.native && frame.native.ownerIdentity === owner.ownerToken)
        requireNotNull(room.roomDriver).requireAttached(frame.native)
        sameEmployeeEnrollmentsNative().retainPreparedEffect(frame, intent, evidence)
    }

    internal fun sameEmployeePolicyActivationsNative(): AndroidLocalCompanyEmployeePolicyActivations {
        employeePolicyActivationsNative?.let { return it }
        return AndroidLocalCompanyEmployeePolicyActivations(
            owner,
            requireNotNull(owner.environment),
            owner.companyAuthority.sameWorkflowCustodyNative(),
            owner.work,
            requireNotNull(owner.historyAnchor),
            owner.companyIssuance,
        ).also { employeePolicyActivationsNative = it }
    }

    override suspend fun readOriginalEmployeePolicyActivations(): LocalCompanyAuthorityResult<LocalCompanyEmployeePolicyActivations> =
        businessOp(operational = true) {
            sameEmployeePolicyActivationsNative().retained()
            employeePolicyActivations ?: LocalCompanyEmployeePolicyActivations(owner, NativeLocalEmployeePolicyActivationAuthority(owner))
                .also { employeePolicyActivations = it }
        }

    override suspend fun preparePolicy(
        requested: LocalEmployeePolicyActivationDefinition,
        original: OriginalNativeHistorySnapshot,
    ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAction> = businessOp(operational = true, newIssuance = true) {
        sameEmployeePolicyActivationsNative().prepare(requested, original)
    }

    override suspend fun approvePolicy(
        action: LocalEmployeePolicyActivationAction,
        login: String,
        secret: CharArray,
    ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> {
        try {
            return businessOp(operational = true, newIssuance = true, secret = secret) { owned ->
                sameEmployeePolicyActivationsNative().approve(action, login, requireNotNull(owned))
            }
        } finally {
            secret.fill('\u0000')
        }
    }

    override suspend fun reviewPolicy(id: DomainId): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAction> =
        businessOp(operational = true, newIssuance = true) { sameEmployeePolicyActivationsNative().review(id) }

    override suspend fun recoverPolicyApproval(id: DomainId): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> =
        businessOp(operational = true, newIssuance = true) { sameEmployeePolicyActivationsNative().recoverApproval(id) }

    override suspend fun recoverPolicyConnection(id: DomainId): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> =
        businessOp(operational = true) { sameEmployeePolicyActivationsNative().recoverConnection(id) }

    override suspend fun retainedPolicies(): LocalCompanyAuthorityResult<List<LocalEmployeePolicyActivationReference>> =
        businessOp(operational = true) { sameEmployeePolicyActivationsNative().retained() }

    override suspend fun beginPolicyDispatch(request: LocalProvisioningRequest): NativeLocalEmployeePolicyActivationDispatch =
        employeeOperation { sameEmployeePolicyActivationsNative().beginDispatch(request) }

    override suspend fun authorizePolicyEffect(
        dispatch: NativeLocalEmployeePolicyActivationDispatch,
        request: LocalProvisioningRequest,
    ): NativeLocalEmployeePolicyActivationPermit? = employeeOperation {
        sameEmployeePolicyActivationsNative().authorizeEffect(dispatch, request)
    }

    override suspend fun lookupPolicyReceipt(request: LocalProvisioningRequest): LocalEmployeePolicyActivationReceiptPermit? =
        employeeOperation { sameEmployeePolicyActivationsNative().lookupReceipt(request) }

    override fun policyEffectPermitCurrent(permit: NativeLocalEmployeePolicyActivationPermit): Boolean =
        employeePolicyActivationsNative?.effectPermitCurrent(permit) == true

    override fun policyOwnCommitCurrent(permit: NativeLocalEmployeePolicyActivationPermit): Boolean =
        employeePolicyActivationsNative?.ownCommitCurrent(permit) == true

    override fun policyReceiptPermitCurrent(permit: LocalEmployeePolicyActivationReceiptPermit): Boolean =
        employeePolicyActivationsNative?.receiptCurrent(permit) == true

    override suspend fun finishPolicyKnownNoEffect(dispatch: NativeLocalEmployeePolicyActivationDispatch): Boolean = employeeOperation {
        check(owner.roomAndRecovery.roomFrame == null)
        sameEmployeePolicyActivationsNative().finishKnownNoEffect(dispatch)
    }

    override suspend fun bindEmployeePolicyActivationFrame(
        native: SelfOwnedNativeRoomFrame,
        permit: NativeLocalEmployeePolicyActivationPermit,
    ): NativeEmployeePolicyActivationFrame = owner.historyOperation {
        val room = owner.roomAndRecovery
        room.requireNotRetailCashierPreview()
        check(room.roomFrame === native && native.ownerIdentity === owner.ownerToken && owner.originalPeer?.isCurrent() == true)
        requireNotNull(room.roomDriver).requireAttached(native)
        sameEmployeePolicyActivationsNative().bindFrame(native, permit)
    }

    override suspend fun retainPolicyPreparedEffect(
        frame: NativeEmployeePolicyActivationFrame,
        intent: NativeHistoryOriginalIntentV2,
        evidence: LocalEmployeePolicyActivationEffectEvidence,
    ): Unit = owner.historyOperation {
        val room = owner.roomAndRecovery
        check(room.roomFrame === frame.native && frame.native.ownerIdentity === owner.ownerToken)
        requireNotNull(room.roomDriver).requireAttached(frame.native)
        sameEmployeePolicyActivationsNative().retainPreparedEffect(frame, intent, evidence)
    }

    // BEGIN isolated same-original device-pairing preparation participant V1.
    private fun sameDevicePairingsNative(): AndroidLocalCompanyDevicePairings {
        devicePairingsNative?.let { return it }
        return AndroidLocalCompanyDevicePairings(
            owner,
            requireNotNull(owner.environment),
            owner.companyAuthority.sameWorkflowCustodyNative(),
            owner.work,
            requireNotNull(owner.historyAnchor),
            owner.companyIssuance,
        ).also { devicePairingsNative = it }
    }

    override suspend fun readOriginalDevicePairings(): LocalCompanyAuthorityResult<LocalCompanyDevicePairings> =
        businessOp(operational = true) {
            sameDevicePairingsNative().retained()
            devicePairings ?: LocalCompanyDevicePairings(owner).also { devicePairings = it }
        }

    internal suspend fun readDeviceReadmissionOriginData(
        read: NativeDeviceAdmissionReadV1,
        deviceId: DomainId,
    ): LocalCompanyAuthorityResult<LocalDeviceReadmissionOriginV1> = businessOp(operational = true) {
        owner.historyRead.requireDeviceAdmissionReadSettledNative(read)
        sameDeviceAdmissionsNative().readmissionOriginData(read, deviceId)
    }

    override suspend fun prepareDevicePairing(
        requested: LocalDevicePairingDefinition,
        original: OriginalNativeHistorySnapshot,
    ): LocalCompanyAuthorityResult<LocalDevicePairingAction> = businessOp(operational = true, newIssuance = true) {
        sameDevicePairingsNative().prepare(requested, original)
    }

    override suspend fun prepareDeviceReadmissionPairing(
        requested: LocalDevicePairingDefinition,
        source: NativeDeviceReadmissionHistoryReadV1,
        original: OriginalNativeHistorySnapshot,
    ): LocalCompanyAuthorityResult<LocalDevicePairingAction> = businessOp(operational = true, newIssuance = true) {
        sameDevicePairingsNative().prepareReadmission(requested, source, original)
    }

    override suspend fun proveDevicePairingTarget(
        action: LocalDevicePairingAction,
        possession: LocalDevicePairingPossession,
        original: OriginalNativeHistorySnapshot,
    ): LocalCompanyAuthorityResult<LocalDevicePairingAction> = businessOp(operational = true, newIssuance = true) {
        sameDevicePairingsNative().proveTarget(action, possession, original)
    }

    override suspend fun approveDevicePairing(
        action: LocalDevicePairingAction,
        login: String,
        secret: CharArray,
    ): LocalCompanyAuthorityResult<LocalDevicePairingApproval> {
        try {
            return businessOp(operational = true, newIssuance = true, secret = secret) { owned ->
                sameDevicePairingsNative().approve(action, login, requireNotNull(owned))
            }
        } finally {
            secret.fill('\u0000')
        }
    }

    override suspend fun reviewDevicePairing(id: DomainId): LocalCompanyAuthorityResult<LocalDevicePairingAction> =
        businessOp(operational = true) { sameDevicePairingsNative().review(id) }

    override suspend fun recoverDevicePairingApproval(id: DomainId): LocalCompanyAuthorityResult<LocalDevicePairingApproval> =
        businessOp(operational = true) { sameDevicePairingsNative().recoverApproval(id) }

    override suspend fun retainedDevicePairings(): LocalCompanyAuthorityResult<List<LocalDevicePairingReference>> =
        businessOp(operational = true) { sameDevicePairingsNative().retained() }

    override suspend fun retireKnownUnsignedDevicePairing(id: DomainId): LocalCompanyAuthorityResult<LocalDevicePairingUnsignedRetirement> =
        businessOp(operational = true, newIssuance = true) { sameDevicePairingsNative().retireKnownUnsigned(id) }

    override suspend fun recoverUnsignedDevicePairingRetirement(id: DomainId): LocalCompanyAuthorityResult<LocalDevicePairingUnsignedRetirement> =
        businessOp(operational = true) { sameDevicePairingsNative().recoverUnsignedRetirement(id) }
    // END isolated same-original device-pairing preparation participant V1.

    internal fun sameDeviceAdmissionsNative(): AndroidLocalCompanyDeviceAdmissions {
        deviceAdmissionsNative?.let { return it }
        return AndroidLocalCompanyDeviceAdmissions(
            owner,
            requireNotNull(owner.environment),
            owner.companyAuthority.sameWorkflowCustodyNative(),
            owner.work,
            requireNotNull(owner.historyAnchor),
            owner.companyIssuance,
            sameDevicePairingsNative(),
        ).also { deviceAdmissionsNative = it }
    }

    internal fun requireOriginalDeviceAdmissionCensusNative(
        requested: LocalDevicePairingDefinition,
        original: OriginalNativeHistorySnapshot,
        dispatchAction: DomainId? = null,
    ) {
        check(original.ownerIdentity === owner.ownerToken)
        if (requested.readmission != null) {
            requireDeviceReadmissionDefinitionNative(requested, original, dispatchAction = dispatchAction)
        } else if (requested.retainedAdmissions.any { it.revision.value != 0L || !it.admitted }) {
            // Revised current rows require the actual complete same-owner source, not
            // reconstruction from old initial admissions or a caller-supplied census.
            val read = owner.historyRead
            val source = read.deviceReadmissionHistoryRead
                ?: selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
            val actual = if (dispatchAction == null) read.requireDeviceReadmissionHistorySettledNative(source)
            else read.requireDeviceReadmissionDispatchSourceNative(source, original, dispatchAction, requested)
            checkNotNull(owner.historyAnchor).requireSameOriginalCut(original)
            if (actual.recordDigest != original.recordDigest || actual.lifetimeId != original.lifetimeId ||
                requested.sdkIdentity == null || requested.masterSdkOriginal == null
            ) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
            }
            if (dispatchAction == null) sameDeviceAdmissionsNative().requireInitialAdmissionSourceState(source, null, requested)
            val master = checkNotNull(original.record.definition).definition.masterAdmission
            if (!initialDeviceAdmissionCensusDataMatches(
                    master, requested.admission, requested.retainedAdmissions, source.admissionRead.admissions,
                )
            ) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
            }
        } else {
            sameDeviceAdmissionsNative().requireGenuineCensus(requested, original, dispatchAction)
        }
    }

    internal fun requireDeviceReadmissionDefinitionNative(
        requested: LocalDevicePairingDefinition,
        original: OriginalNativeHistorySnapshot,
        suppliedSource: NativeDeviceReadmissionHistoryReadV1? = null,
        dispatchAction: DomainId? = null,
    ) {
        check(original.ownerIdentity === owner.ownerToken)
        val input = requested.readmission ?: selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        val read = owner.historyRead
        val source = read.deviceReadmissionHistoryRead
            ?: selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        if (suppliedSource != null && suppliedSource !== source) selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        val actual = if (dispatchAction == null) read.requireDeviceReadmissionHistorySettledNative(source)
        else read.requireDeviceReadmissionDispatchSourceNative(source, original, dispatchAction)
        checkNotNull(owner.historyAnchor).requireSameOriginalCut(original)
        if (actual.recordDigest != original.recordDigest || actual.lifetimeId != original.lifetimeId) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        }
        val old = sameDeviceAdmissionsNative().readmissionOriginData(
            source.admissionRead, input.retiredAdmission.deviceId, dispatchAction,
        )
        val before = source.admissionRead.admissions.singleOrNull { it.deviceId == input.retiredAdmission.deviceId }
            ?: selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        val expected = try {
            LocalDevicePairingDefinition.captureReadmission(
                LocalDeviceReadmissionDefinitionV1.capture(
                    requested.request.requestId, input.mode, old, before, input.sdkIdentity, source.admissionRead.admissions,
                ),
            )
        } catch (_: IllegalArgumentException) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        }
        val a = expected.copyWireBytes()
        val b = requested.copyWireBytes()
        try {
            if (!a.contentEquals(b)) selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        } finally {
            a.fill(0)
            b.fill(0)
        }
    }

    override suspend fun beginDeviceAdmission(id: DomainId): NativeLocalDeviceAdmissionDispatch = employeeOperation {
        sameDeviceAdmissionsNative().beginDispatch(id)
    }

    override suspend fun authorizeDeviceAdmission(
        dispatch: NativeLocalDeviceAdmissionDispatch,
        request: LocalProvisioningRequest,
    ): NativeLocalDeviceAdmissionPermit? = employeeOperation {
        sameDeviceAdmissionsNative().authorizeEffect(dispatch, request)
    }

    override suspend fun finishUnusedDeviceAdmission(dispatch: NativeLocalDeviceAdmissionDispatch): Boolean = employeeOperation {
        check(owner.roomAndRecovery.roomFrame == null)
        sameDeviceAdmissionsNative().finishKnownNoEffect(dispatch)
    }

    override suspend fun lookupOriginalDeviceAdmission(id: DomainId): LocalDeviceAdmissionReceiptPermit? = employeeOperation {
        sameDeviceAdmissionsNative().lookupReceipt(id)
    }

    override suspend fun readRetainedDeviceAdmissionReceipts():
        LocalCompanyAuthorityResult<List<Pair<LocalDevicePairingReference, LocalDeviceAdmissionReceiptPermit?>>> =
        businessOp(operational = true) { sameDeviceAdmissionsNative().readRetainedReceipts() }

    override fun deviceAdmissionPermitCurrent(permit: NativeLocalDeviceAdmissionPermit): Boolean =
        deviceAdmissionsNative?.effectPermitCurrent(permit) == true

    override fun deviceAdmissionOwnCommitCurrent(permit: NativeLocalDeviceAdmissionPermit): Boolean =
        deviceAdmissionsNative?.ownCommitCurrent(permit) == true

    override fun deviceAdmissionReceiptCurrent(permit: LocalDeviceAdmissionReceiptPermit): Boolean =
        deviceAdmissionsNative?.receiptCurrent(permit) == true

    override suspend fun bindDeviceAdmissionFrame(
        native: SelfOwnedNativeRoomFrame,
        permit: NativeLocalDeviceAdmissionPermit,
    ): NativeDeviceAdmissionFrame = owner.historyOperation {
        val room = owner.roomAndRecovery
        room.requireNotRetailCashierPreview()
        check(room.roomFrame === native && native.ownerIdentity === owner.ownerToken && owner.originalPeer?.isCurrent() == true)
        requireNotNull(room.roomDriver).requireAttached(native)
        sameDeviceAdmissionsNative().bindFrame(native, permit)
    }

    override suspend fun retainDeviceAdmissionEffect(
        frame: NativeDeviceAdmissionFrame,
        intent: NativeHistoryOriginalIntentV2,
        evidence: NativeDeviceAdmissionEffectProof,
    ): Unit = owner.historyOperation {
        val room = owner.roomAndRecovery
        check(room.roomFrame === frame.native && frame.native.ownerIdentity === owner.ownerToken)
        requireNotNull(room.roomDriver).requireAttached(frame.native)
        sameDeviceAdmissionsNative().retainPreparedEffect(frame, intent, evidence)
    }
}
