package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId

/**
 * Original read-only history sessions, settled-checkpoint reads, post-close reobservation,
 * read-delivery completion, ledger history selection, and device-readmission history reads for
 * [AndroidSelfOwnedInstallationLifetime]. Shares the lifetime's single
 * [AndroidSelfOwnedInstallationLifetime.ownerToken], [AndroidSelfOwnedInstallationLifetime.work],
 * and [AndroidSelfOwnedInstallationLifetime.historyDeliveryGate].
 */
internal class SelfOwnedHistoryReadController : SelfOwnedDeviceAdmissionReadOwnerV1 {
    private lateinit var owner: AndroidSelfOwnedInstallationLifetime
    internal fun attach(lifetime: AndroidSelfOwnedInstallationLifetime) { check(!::owner.isInitialized); owner = lifetime }

    internal var historyStorage: AndroidSelfOwnedHistoryReadStorage? = null
    internal var historyClose: SelfOwnedNativeHistoryReadClosed? = null
    internal var checkpointHistoryClose: SelfOwnedNativeHistoryCheckpointReadClosed? = null
    internal var historyDelivery: OriginalNativeHistorySnapshot? = null // Guarded by owner.historyDeliveryGate.
    internal var historyEmployeeDelivery: NativeEmployeeEnrollmentHistorySelection? = null // Same exact closed read; guarded by owner.historyDeliveryGate.
    internal var historyPolicyDelivery: NativeEmployeePolicyActivationHistorySelection? = null // Same actual EVENTS/LINEAGE/close token.
    internal var historyBusinessPublicationDelivery: NativeBusinessPublicationHistorySelection? = null
    internal var historyDeviceAdmissionDelivery: NativeDeviceAdmissionHistorySelection? = null
    internal var historyReceiptMembershipDelivery: SelfOwnedNativeReceiptMembershipData? = null
    internal var checkpointHistoryDelivery: SelfOwnedNativeCheckpointReadDelivery? = null
    internal var deviceAdmissionRead: NativeDeviceAdmissionReadV1? = null
    internal var deviceReadmissionHistoryStorage: AndroidSelfOwnedHistoryReadStorage? = null
    internal var deviceReadmissionHistoryRead: NativeDeviceReadmissionHistoryReadV1? = null
    internal var deviceReadmissionHistoryClose: SelfOwnedNativeHistoryReadClosed? = null

    internal fun clearDeliveriesUnderGate(abandonReceipt: Boolean, retireCheckpoint: Boolean) {
        historyDelivery = null; historyEmployeeDelivery = null; historyPolicyDelivery = null
        historyBusinessPublicationDelivery = null; historyDeviceAdmissionDelivery = null
        if (abandonReceipt && historyReceiptMembershipDelivery != null) owner.roomAndRecovery.receiptMembershipData?.abandonDeliveryNoIo()
        historyReceiptMembershipDelivery = null
        if (retireCheckpoint) { checkpointHistoryDelivery?.consumed = true; checkpointHistoryDelivery = null }
    }

    internal fun closeDeviceReadmissionHistoryNative() {
        deviceReadmissionHistoryStorage?.closeNative()
        deviceReadmissionHistoryStorage = null; deviceReadmissionHistoryRead = null; deviceReadmissionHistoryClose = null
    }

    internal fun closeHistoryStorageNative() {
        historyStorage?.closeNative(); historyStorage = null; historyClose = null; checkpointHistoryClose = null
    }

    internal suspend fun readOwnedOriginalNativeBinding(): SelfOwnedNativeReadResult =
        if (owner.journal?.format == SelfOwnedOriginalFormat.V2) SelfOwnedNativeReadResult.Unresolved(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
        else try {
            owner.historyOperation {
                val state = owner.readOriginalStateNative()
                val binding = state.originalBinding as? SelfOwnedNativeBindingV1 ?: selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
                SelfOwnedNativeReadResult.Retained(owner.view(state), binding)
            }
        } catch (failure: NativeHistoryUnavailable) { SelfOwnedNativeReadResult.Unresolved(failure.reason) }

    /** Desktop V2 transferred-owner read. A V1 (Android) owner refuses without reading. */
    internal suspend fun readOwnedOriginalNativeBindingV2(): SelfOwnedNativeReadResultV2 =
        if (owner.journal?.format != SelfOwnedOriginalFormat.V2) SelfOwnedNativeReadResultV2.Unresolved(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
        else try {
            owner.historyOperation {
                val state = owner.readOriginalStateNative()
                val binding = state.originalBinding as? SelfOwnedNativeBindingV2 ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                SelfOwnedNativeReadResultV2.Retained(owner.view(state), binding)
            }
        } catch (failure: NativeHistoryUnavailable) { SelfOwnedNativeReadResultV2.Unresolved(failure.reason) }

    internal suspend fun snapshotOriginal(): OriginalNativeHistorySnapshot = owner.historyOperation {
        requireNotNull(owner.historyAnchor).snapshotOriginal()
    }

    /** Only the actual operational existing-only lifetime can yield its recorded SDK original. */
    internal suspend fun yieldExistingMasterSdkForHost(
        expectedCurrentSnapshot: OriginalNativeHistorySnapshot,
    ): LocalMasterSdkOriginal = owner.historyOperation {
        val room = owner.roomAndRecovery
        check(owner.acquisitionKind == AndroidSelfOwnedInstallationLifetime.AcquisitionKind.EXISTING_ORIGINAL &&
            synchronized(owner.contextGate) { owner.contextPhase == AndroidSelfOwnedInstallationLifetime.ContextPhase.TRANSFERRED })
        check(!owner.masterSdkConstructionEntered && owner.masterSdkOwner == null &&
            owner.masterSdkOriginal == null && owner.initialCompanion == null)
        val driver = checkNotNull(room.roomDriver); val peer = checkNotNull(owner.originalPeer)
        check(room.isOriginalRoomOpenDriver(driver) && room.roomFrame == null && historyStorage == null &&
            room.historyPager == null && peer.isCurrent())
        val actual = requireNotNull(owner.historyAnchor).requireSameOriginalCut(expectedCurrentSnapshot)
        val record = actual.record
        if (record.recordFormat < SelfOwnedNativeHistoryWireV2.MASTER_SDK_ORIGINAL_RECORD_FORMAT || record.masterSdkOriginal == null)
            selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        check(record.pending == null && record.issuerAcknowledgement != null && record.nativeDatabase != null &&
            record.parent != null && record.receipt != null && record.roleIntent?.role == NativeHistoryDesiredRoleV2.RUN &&
            peer.scope == record.allocation.coordinates.scope && peer.deviceId == record.allocation.coordinates.deviceId)
        val original = checkNotNull(record.masterSdkOriginal)
        check(original.compositionProfile == owner.compositionProfile &&
            original.appId == owner.compositionProfile.appId(record.allocation.coordinates.scope))
        original
    }

    private suspend fun <T> runHistoryReadOpen(body: () -> T): T {
        val result = owner.work.run {
            object : AndroidOwnedTask<T> {
                override fun execute(): T = body()
                override fun discard(value: T) { owner.denyDataUse(); owner.requestHistoryLifetimeClose() }
                override fun clearInputs() = Unit
            }
        }
        return when (result) {
            is AndroidOwnedResult.Value -> result.value
            is AndroidOwnedResult.Unavailable -> {
                if (result.reason != SelfOwnedInstallationFailureV1.BUSY) { owner.denyDataUse(); owner.requestHistoryLifetimeClose() }
                throw NativeHistoryUnavailable(result.reason)
            }
        }
    }

    internal suspend fun openOriginalReadOnly(): SelfOwnedNativeHistoryReadSession = runHistoryReadOpen {
        requireNotNull(owner.environment).requireExistingOriginalObservation()
        owner.requireDataNative(); check(owner.historyClaimed.get())
        val room = owner.roomAndRecovery
        if (historyStorage != null || historyClose != null || checkpointHistoryClose != null ||
            room.historyPager != null || room.receiptMembershipConstructionEntered ||
            synchronized(owner.historyDeliveryGate) {
                historyDelivery != null || checkpointHistoryDelivery != null ||
                    room.admittedRoomRead != null || room.admittedCheckpointRoomRead != null
            }
        ) selfOwnedFail(SelfOwnedInstallationFailureV1.BUSY)
        val ownedAnchor = requireNotNull(owner.historyAnchor)
        val original = ownedAnchor.snapshotOriginal()
        // Existing-only original company registry/root/worker; no Room pool, peer, credential or second owner.
        val employees = selectOriginalEmployeeHistoryNative(original)
        val policies = selectOriginalPolicyHistoryNative(original)
        val publications = selectOriginalBusinessPublicationHistoryNative(original)
        val admissions = selectOriginalDeviceAdmissionHistoryNative(original)
        val candidate = AndroidSelfOwnedHistoryReadStorage(
            owner, owner.work, requireNotNull(owner.environment), requireNotNull(owner.namespace), ownedAnchor,
            requireNotNull(owner.material), owner.ownerToken, original, employees, policies, publications, admissions,
        )
        historyStorage = candidate // Retain BEFORE the first raw pin/driver/statement open.
        candidate.openNative()
        SelfOwnedNativeHistoryReadSession(candidate, original, employees, policies, publications, admissions)
    }

    internal fun historyReadActuallyClosedNative(storage: AndroidSelfOwnedHistoryReadStorage, close: SelfOwnedNativeHistoryReadClosed) {
        check(historyStorage === storage && storage.ownsClose(close) && historyClose == null && checkpointHistoryClose == null)
        historyClose = close
    }

    internal suspend fun openSettledCheckpointReadOnly(): SelfOwnedNativeHistoryCheckpointReadSession = runHistoryReadOpen {
        requireNotNull(owner.environment).requireExistingOriginalObservation()
        owner.requireDataNative(); check(owner.historyClaimed.get())
        val room = owner.roomAndRecovery
        if (historyStorage != null || historyClose != null || checkpointHistoryClose != null ||
            room.historyPager != null || room.historyPagerClose != null || room.receiptMembershipConstructionEntered ||
            room.roomDriver != null || room.roomFrame != null ||
            synchronized(owner.historyDeliveryGate) {
                historyDelivery != null || checkpointHistoryDelivery != null ||
                    room.admittedRoomRead != null || room.admittedCheckpointRoomRead != null
            }
        ) selfOwnedFail(SelfOwnedInstallationFailureV1.BUSY)
        val ownedAnchor = requireNotNull(owner.historyAnchor)
        val original = ownedAnchor.snapshotOriginal()
        val record = original.record
        if (record.nativeDatabase == null || record.parent == null || record.pending != null ||
            record.firstChild == null || record.receipt == null || record.issuerAcknowledgement == null ||
            record.attempt?.phase != NativeHistoryAttemptPhaseV2.COMPLETED ||
            record.retiredAttempts.any { it.issuerRetirementDigest == null }
        ) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        val authority = owner.companyAuthority
        val additionalBranch = authority.isAdditionalBranchInstallation()
        if (additionalBranch) {
            check(original.record.businessPublicationObservations.isEmpty() && original.record.pending?.businessPublications == null)
            authority.requireAdditionalBranchOriginVerified()
        }
        val companyContainer = if (additionalBranch) false else {
            val registry = authority.sameOriginalIssuerRegistryNeutral()
            val holds = authority.holdsCompanyContainer(registry)
            if (!holds) requireOriginalBusinessPublicationAbsenceNative(registry, original)
            holds
        }
        val employees = if (companyContainer) selectOriginalEmployeeHistoryNative(original) else null
        val policies = if (companyContainer) selectOriginalPolicyHistoryNative(original) else null
        val publications = if (companyContainer) selectOriginalBusinessPublicationHistoryNative(original) else null
        val admissions = if (companyContainer) selectOriginalDeviceAdmissionHistoryNative(original) else null
        val candidate = AndroidSelfOwnedHistoryReadStorage(
            owner, owner.work, requireNotNull(owner.environment), requireNotNull(owner.namespace), ownedAnchor,
            requireNotNull(owner.material), owner.ownerToken, original, employees, policies, publications, admissions,
            frameRead = null, readMode = AndroidSelfOwnedHistoryReadStorage.ReadMode.SETTLED_CHECKPOINT,
        )
        historyStorage = candidate
        candidate.openNative()
        SelfOwnedNativeHistoryCheckpointReadSession(candidate, original, employees, policies, publications, admissions)
    }

    internal fun checkpointHistoryReadActuallyClosedNative(
        storage: AndroidSelfOwnedHistoryReadStorage,
        close: SelfOwnedNativeHistoryCheckpointReadClosed,
    ) {
        check(historyStorage === storage && storage.ownsCheckpointClose(close) && historyClose == null && checkpointHistoryClose == null)
        checkpointHistoryClose = close
    }

    internal suspend fun reobserveCheckpointReadAfterActualClose(
        close: SelfOwnedNativeHistoryCheckpointReadClosed,
    ): OriginalNativeHistorySnapshot = reobserveCheckpointRead(close, retainDelivery = false).original

    internal suspend fun reobserveCheckpointReadForAdmissionAfterActualClose(
        close: SelfOwnedNativeHistoryCheckpointReadClosed,
    ): SelfOwnedNativeCheckpointReadDelivery = reobserveCheckpointRead(close, retainDelivery = true)

    private suspend fun reobserveCheckpointRead(
        close: SelfOwnedNativeHistoryCheckpointReadClosed,
        retainDelivery: Boolean,
    ): SelfOwnedNativeCheckpointReadDelivery = owner.historyOperation {
        owner.work.roomCoroutines.traceStage("history-checkpoint-read-reobserve-started")
        val storage = requireNotNull(historyStorage); val room = owner.roomAndRecovery
        check(room.roomDriver == null && room.roomFrame == null && synchronized(owner.historyDeliveryGate) {
            historyDelivery == null && checkpointHistoryDelivery == null &&
                room.admittedRoomRead == null && room.admittedCheckpointRoomRead == null
        })
        check(checkpointHistoryClose === close && historyClose == null && storage.ownsCheckpointClose(close) &&
            close.ownerIdentity === owner.ownerToken && !close.consumed && close.completeBoundedSelection &&
            room.receiptMembershipData == null)
        val actual = requireNotNull(owner.historyAnchor).requireSameOriginalCut(close.original)
        storage.reobserveOriginalFileAfterActualCheckpointClose(close)
        val employees = close.employeeSelection; val policies = close.policySelection
        val publications = close.businessPublicationSelection; val admissions = close.deviceAdmissionSelection
        check(employees === storage.employeeSelection && policies === storage.policySelection &&
            publications === storage.businessPublicationSelection && admissions === storage.deviceAdmissionSelection)
        val authority = owner.companyAuthority
        if (authority.isAdditionalBranchInstallation()) {
            check(employees == null && policies == null && publications == null && admissions == null)
            check(close.original.record.businessPublicationObservations.isEmpty() && close.original.record.pending?.businessPublications == null)
            authority.requireAdditionalBranchOriginVerified()
        } else if (employees == null && policies == null && publications == null && admissions == null) {
            requireOriginalBusinessPublicationAbsenceNative(requireNotNull(owner.provisionerCandidate), close.original)
        } else {
            reobserveLedgerSelectionsAfterCloseNative(close.original, employees, policies, publications, admissions)
        }
        close.consumed = true; historyStorage = null; checkpointHistoryClose = null
        val delivery = SelfOwnedNativeCheckpointReadDelivery(
            owner.ownerToken, Any(), actual, employees, policies, publications, admissions,
        )
        synchronized(owner.historyDeliveryGate) {
            if (owner.dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
            check(historyDelivery == null && checkpointHistoryDelivery == null &&
                room.admittedRoomRead == null && room.admittedCheckpointRoomRead == null)
            if (retainDelivery) checkpointHistoryDelivery = delivery else delivery.consumed = true
        }
        owner.work.roomCoroutines.traceStage("history-checkpoint-read-reobserve-returned")
        delivery
    }

    internal fun abandonCheckpointReadDelivery(delivery: SelfOwnedNativeCheckpointReadDelivery) {
        synchronized(owner.historyDeliveryGate) {
            owner.work.requireActive()
            if (owner.dataUseDeniedNoIo() || checkpointHistoryDelivery !== delivery || delivery.consumed || delivery.ownerIdentity !== owner.ownerToken)
                selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
            delivery.consumed = true; checkpointHistoryDelivery = null
        }
    }

    internal suspend fun reobserveAfterActualClose(close: SelfOwnedNativeHistoryReadClosed): OriginalNativeHistorySnapshot =
        owner.historyOperation {
            owner.work.roomCoroutines.traceStage("history-read-reobserve-started")
            val storage = requireNotNull(historyStorage); val room = owner.roomAndRecovery
            check(synchronized(owner.historyDeliveryGate) {
                historyDelivery == null && checkpointHistoryDelivery == null &&
                    room.admittedRoomRead == null && room.admittedCheckpointRoomRead == null
            })
            check(historyClose === close && checkpointHistoryClose == null && storage.ownsClose(close) &&
                close.ownerIdentity === owner.ownerToken && !close.consumed && close.completeTraversal)
            val receiptData = room.receiptMembershipData
            if (receiptData != null) {
                check(receiptData.belongsToReadNative(close.sessionIdentity))
                receiptData.requireCompletedBuildParkedNative()
            }
            val actual = requireNotNull(owner.historyAnchor).requireSameOriginalCut(close.original)
            storage.reobserveOriginalFileAfterActualClose(close)
            val employees = close.employeeSelection; check(employees === storage.employeeSelection)
            val policies = close.policySelection; check(policies === storage.policySelection)
            val publications = close.businessPublicationSelection; check(publications === storage.businessPublicationSelection)
            val admissions = close.deviceAdmissionSelection; check(admissions === storage.deviceAdmissionSelection)
            val authority = owner.companyAuthority
            if (authority.isAdditionalBranchInstallation()) {
                check(employees == null && policies == null && publications == null && admissions == null)
                check(close.original.record.businessPublicationObservations.isEmpty() && close.original.record.pending?.businessPublications == null)
                authority.requireAdditionalBranchOriginVerified()
            } else {
                reobserveLedgerSelectionsAfterCloseNative(close.original, employees, policies, publications, admissions)
            }
            close.consumed = true; historyStorage = null; historyClose = null // Forget only a genuinely closed, reobserved session.
            synchronized(owner.historyDeliveryGate) {
                if (owner.dataUseDeniedNoIo()) selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
                check(historyDelivery == null && checkpointHistoryDelivery == null &&
                    room.admittedRoomRead == null && room.admittedCheckpointRoomRead == null)
                historyDelivery = actual; historyEmployeeDelivery = employees; historyPolicyDelivery = policies
                historyBusinessPublicationDelivery = publications; historyDeviceAdmissionDelivery = admissions
                historyReceiptMembershipDelivery = if (receiptData != null) room.receiptMembershipDataHandle else null
            }
            owner.work.roomCoroutines.traceStage("history-read-reobserve-returned")
            actual
        }

    private fun reobserveLedgerSelectionsAfterCloseNative(
        original: OriginalNativeHistorySnapshot,
        employees: NativeEmployeeEnrollmentHistorySelection?,
        policies: NativeEmployeePolicyActivationHistorySelection?,
        publications: NativeBusinessPublicationHistorySelection?,
        admissions: NativeDeviceAdmissionHistorySelection?,
    ) {
        val authority = owner.companyAuthority; val custody = owner.employeeAndDeviceCustody
        if (employees != null) requireNotNull(custody.employeeEnrollmentsNative).reobserveOriginalHistory(employees, original)
        else authority.requireOriginalOnlyIssuerNative(requireNotNull(owner.provisionerCandidate))
        if (policies != null) requireNotNull(custody.employeePolicyActivationsNative).reobserveOriginalHistory(policies, original)
        else authority.requireOriginalOnlyIssuerNative(requireNotNull(owner.provisionerCandidate))
        if (publications != null) requireNotNull(owner.businessPublicationsDelegate.businessPublicationsNative).reobserveOriginalHistory(publications, original)
        else requireOriginalBusinessPublicationAbsenceNative(requireNotNull(owner.provisionerCandidate), original)
        if (admissions != null) requireNotNull(custody.deviceAdmissionsNative).reobserveOriginalHistory(admissions, original)
        else authority.requireOriginalOnlyIssuerNative(requireNotNull(owner.provisionerCandidate))
    }

    internal fun completeOriginalReadDelivery(afterClose: OriginalNativeHistorySnapshot) {
        synchronized(owner.historyDeliveryGate) {
            owner.work.requireActive()
            if (owner.dataUseDeniedNoIo() || historyDelivery !== afterClose || afterClose.ownerIdentity !== owner.ownerToken)
                selfOwnedFail(SelfOwnedInstallationFailureV1.NATIVE_RETIRED)
            // Receipt-only delivery grants no employee/policy custody.
            clearDeliveriesUnderGate(abandonReceipt = true, retireCheckpoint = false)
        }
    }

    private fun <T> selectCompanyLedgerHistoryNative(select: () -> T): T? {
        val authority = owner.companyAuthority
        if (authority.isAdditionalBranchInstallation()) { authority.requireAdditionalBranchOriginVerified(); return null }
        val registry = authority.sameOriginalIssuerRegistryNeutral()
        if (!authority.holdsCompanyContainer(registry)) { authority.requireOriginalOnlyIssuerNative(registry); return null }
        return select()
    }

    internal fun selectOriginalEmployeeHistoryNative(original: OriginalNativeHistorySnapshot): NativeEmployeeEnrollmentHistorySelection? =
        selectCompanyLedgerHistoryNative { owner.employeeAndDeviceCustody.sameEmployeeEnrollmentsNative().selectOriginalHistory(original) }

    internal fun selectOriginalPolicyHistoryNative(original: OriginalNativeHistorySnapshot): NativeEmployeePolicyActivationHistorySelection? =
        selectCompanyLedgerHistoryNative { owner.employeeAndDeviceCustody.sameEmployeePolicyActivationsNative().selectOriginalHistory(original) }

    internal fun selectOriginalBusinessPublicationHistoryNative(original: OriginalNativeHistorySnapshot): NativeBusinessPublicationHistorySelection? {
        val authority = owner.companyAuthority
        if (authority.isAdditionalBranchInstallation()) {
            check(original.record.businessPublicationObservations.isEmpty() && original.record.pending?.businessPublications == null)
            requireNotNull(owner.historyAnchor).requireSameOriginalCut(original)
            authority.requireAdditionalBranchOriginVerified()
            return null
        }
        val registry = authority.sameOriginalIssuerRegistryNeutral()
        if (!authority.holdsCompanyContainer(registry)) { requireOriginalBusinessPublicationAbsenceNative(registry, original); return null }
        requireNotNull(owner.historyAnchor).requireSameOriginalCut(original)
        return owner.businessPublicationsDelegate.sameBusinessPublicationsNative().selectOriginalHistory(original)
    }

    /** Proven issuer-only history cannot contain a company business-publication observation. */
    internal fun requireOriginalBusinessPublicationAbsenceNative(registry: SelfOwnedOriginalRegistryStore, original: OriginalNativeHistorySnapshot) {
        check(original.record.businessPublicationObservations.isEmpty() && original.record.pending?.businessPublications == null)
        requireNotNull(owner.historyAnchor).requireSameOriginalCut(original)
        owner.companyAuthority.requireOriginalOnlyIssuerNative(registry)
    }

    internal fun selectOriginalDeviceAdmissionHistoryNative(original: OriginalNativeHistorySnapshot): NativeDeviceAdmissionHistorySelection? =
        selectCompanyLedgerHistoryNative { owner.employeeAndDeviceCustody.sameDeviceAdmissionsNative().selectOriginalHistory(original) }

    override suspend fun readDeviceAdmissionsForReadmission(frame: SelfOwnedNativeRoomFrame): NativeDeviceAdmissionReadV1 {
        val sealed = owner.historyOperation {
            requireDeviceAdmissionReadFrameNative(frame); deviceAdmissionRead = null
            checkNotNull(owner.roomAndRecovery.roomDriver).readDeviceAdmissionCiphertexts(frame)
        }
        val key = ProtectedStorageKeyReference(frame.original.record.allocation.coordinates.storageKeyId)
        val admissions = sealed.map { selected ->
            val opened = checkNotNull(owner.nativeSecurity).open(key, selected.binding, selected)
            if (opened !is LocalOpenResult.Opened) throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            val bytes = opened.copyPlaintext()
            try { LocalDeviceAdmissionPlaintextCodecV1.decode(selected.binding, bytes) } finally { bytes.fill(0) }
        }
        return owner.historyOperation {
            requireDeviceAdmissionReadFrameNative(frame)
            NativeDeviceAdmissionReadV1(owner.ownerToken, frame, admissions).also { deviceAdmissionRead = it }
        }
    }

    override suspend fun readDeviceReadmissionOriginData(
        read: NativeDeviceAdmissionReadV1,
        deviceId: DomainId,
    ): LocalCompanyAuthorityResult<LocalDeviceReadmissionOriginV1> =
        owner.employeeAndDeviceCustody.readDeviceReadmissionOriginData(read, deviceId)

    private fun requireDeviceAdmissionReadFrameNative(frame: SelfOwnedNativeRoomFrame) {
        owner.requireDataNative()
        val room = owner.roomAndRecovery
        check(owner.historyClaimed.get() && owner.originalPeer?.isCurrent() == true && room.roomFrame === frame &&
            frame.ownerIdentity === owner.ownerToken && frame.nativeBegan && !frame.finalized && !frame.consumed &&
            frame.nativeDisposition == SelfOwnedNativeSqlDisposition.UNKNOWN && frame.original.record.parent != null)
        checkNotNull(room.roomDriver).requireAttached(frame)
        checkNotNull(owner.historyAnchor).requireSameOriginalCut(frame.original)
    }

    /** Read settlement/current cut only, never admission/history/head authority. */
    internal fun requireDeviceAdmissionReadSettledNative(value: NativeDeviceAdmissionReadV1) {
        owner.requireDataNative(); owner.work.requireActive()
        val frame = value.frame
        check(value.ownerIdentity === owner.ownerToken && deviceAdmissionRead === value && owner.roomAndRecovery.roomFrame == null &&
            frame.ownerIdentity === owner.ownerToken && frame.consumed && frame.finalized && frame.nativeBegan &&
            frame.nativeDisposition == SelfOwnedNativeSqlDisposition.COMMITTED && frame.preparedChild == null && frame.preparedIntentDigest == null)
        checkNotNull(owner.historyAnchor).requireSameOriginalCut(frame.original)
    }

    override suspend fun openDeviceReadmissionHistoryRead(read: NativeDeviceAdmissionReadV1): NativeDeviceReadmissionHistoryReadV1 =
        owner.historyOperation {
            val frame = read.frame
            requireDeviceAdmissionReadFrameNative(frame)
            check(read.ownerIdentity === owner.ownerToken && deviceAdmissionRead === read &&
                historyStorage == null && historyClose == null && checkpointHistoryClose == null)
            deviceReadmissionHistoryStorage?.let { prior -> check(prior.ownsClose(checkNotNull(deviceReadmissionHistoryClose))) }
            deviceReadmissionHistoryStorage = null; deviceReadmissionHistoryRead = null; deviceReadmissionHistoryClose = null
            val original = frame.original
            val employees = selectOriginalEmployeeHistoryNative(original)
            val policies = selectOriginalPolicyHistoryNative(original)
            val publications = selectOriginalBusinessPublicationHistoryNative(original)
            val admissions = selectOriginalDeviceAdmissionHistoryNative(original)
            val loan = checkNotNull(owner.roomAndRecovery.roomDriver).borrowHistoryRead(frame)
            val candidate = AndroidSelfOwnedHistoryReadStorage(
                owner, owner.work, requireNotNull(owner.environment), requireNotNull(owner.namespace),
                requireNotNull(owner.historyAnchor), requireNotNull(owner.material), owner.ownerToken,
                original, employees, policies, publications, admissions, loan,
            )
            deviceReadmissionHistoryStorage = candidate // Retain before any source statement.
            candidate.openNative()
            val session = SelfOwnedNativeHistoryReadSession(candidate, original, employees, policies, publications, admissions)
            NativeDeviceReadmissionHistoryReadV1(owner.ownerToken, read, session).also { deviceReadmissionHistoryRead = it }
        }

    internal fun deviceReadmissionHistoryReadClosedNative(
        storage: AndroidSelfOwnedHistoryReadStorage,
        closed: SelfOwnedNativeHistoryReadClosed,
    ) {
        check(deviceReadmissionHistoryStorage === storage && storage.ownsClose(closed) &&
            deviceReadmissionHistoryClose == null && owner.roomAndRecovery.roomFrame != null)
        deviceReadmissionHistoryClose = closed
    }

    override suspend fun reobserveDeviceReadmissionHistoryRead(source: NativeDeviceReadmissionHistoryReadV1): OriginalNativeHistorySnapshot =
        owner.historyOperation { requireDeviceReadmissionHistorySettledNative(source) }

    internal fun requireDeviceReadmissionHistorySettledNative(source: NativeDeviceReadmissionHistoryReadV1): OriginalNativeHistorySnapshot {
        requireDeviceAdmissionReadSettledNative(source.admissionRead)
        val closed = checkNotNull(deviceReadmissionHistoryClose); val storage = checkNotNull(deviceReadmissionHistoryStorage)
        check(source.ownerIdentity === owner.ownerToken && deviceReadmissionHistoryRead === source &&
            source.session.controller === storage && source.session.original === source.admissionRead.frame.original &&
            storage.ownsClose(closed) && closed.completeTraversal && !closed.consumed && closed.original === source.session.original)
        // Source-loan release, NOT an original-file close/startup admission.
        return checkNotNull(owner.historyAnchor).requireSameOriginalCut(closed.original)
    }

    /** Separate active-writer check; borrows neither a startup close nor another loan. */
    internal fun requireDeviceReadmissionDispatchSourceNative(
        source: NativeDeviceReadmissionHistoryReadV1,
        original: OriginalNativeHistorySnapshot,
        actionId: DomainId,
        initial: LocalDevicePairingDefinition? = null,
    ): OriginalNativeHistorySnapshot {
        owner.requireDataNative(); owner.work.requireActive()
        val read = source.admissionRead; val before = read.frame
        check(read.ownerIdentity === owner.ownerToken && deviceAdmissionRead === read &&
            before.ownerIdentity === owner.ownerToken && before.consumed && before.finalized && before.nativeBegan &&
            before.nativeDisposition == SelfOwnedNativeSqlDisposition.COMMITTED && before.preparedChild == null && before.preparedIntentDigest == null)
        val room = owner.roomAndRecovery
        room.roomFrame?.let { active ->
            check(active.ownerIdentity === owner.ownerToken && active.original === original && active.nativeBegan &&
                !active.finalized && !active.consumed && active.preparedChild == null && active.preparedIntentDigest == null &&
                active.nativeDisposition == SelfOwnedNativeSqlDisposition.UNKNOWN)
            checkNotNull(room.roomDriver).requireAttached(active)
        }
        val closed = checkNotNull(deviceReadmissionHistoryClose); val storage = checkNotNull(deviceReadmissionHistoryStorage)
        check(source.ownerIdentity === owner.ownerToken && deviceReadmissionHistoryRead === source &&
            source.session.controller === storage && source.session.original === before.original && storage.ownsClose(closed) &&
            closed.completeTraversal && !closed.consumed && closed.original === source.session.original)
        val actual = checkNotNull(owner.historyAnchor).requireSameOriginalCut(closed.original)
        check(actual.recordDigest == original.recordDigest && actual.lifetimeId == original.lifetimeId)
        val admissions = owner.employeeAndDeviceCustody.sameDeviceAdmissionsNative()
        if (initial == null) admissions.requireReadmissionSourceState(source, actionId)
        else admissions.requireInitialAdmissionSourceState(source, actionId, initial)
        return actual
    }

    internal fun view(state: SelfOwnedOriginalJournalState): SelfOwnedNativeMaterialView {
        val ownedJournal = requireNotNull(owner.journal)
        val point = requireNotNull(owner.signing).originalPoint()
        val fingerprint = try { AndroidP256Primitives.hashHex(point) } finally { point.fill(0) }
        val binding = state.originalBinding.copyWireBytes()
        val digest = try { AndroidP256Primitives.hashHex(binding) } finally { binding.fill(0) }
        return when (state) {
            is SelfOwnedOriginalJournalState.V1 -> {
                val original = ownedJournal.intent().source.preparationBody
                val bindingBody = state.originalBinding.body()
                val storageSecurity = try {
                    storageKeySecurity(SelfOwnedNativeInstallationWireV1.decodeBindingBody(bindingBody).storageSecurity)
                } finally { bindingBody.fill(0) }
                SelfOwnedNativeMaterialView(
                    original.coordinates, original.target, original.branchName, original.protection,
                    fingerprint, digest, storageSecurity, state.newCeremoniesAllowed && !owner.ceremoniesDenied.get(),
                )
            }
            is SelfOwnedOriginalJournalState.V2 -> {
                val source = ownedJournal.intentV2().source
                val bindingBody = state.originalBinding.body()
                val storageSecurity = try {
                    when (val decoded = SelfOwnedNativeInstallationWireV2.decodeBindingBody(bindingBody)) {
                        is SelfOwnedInstalledIdentityResultV2.Data -> storageKeySecurity(decoded.value.storageSecurity)
                        is SelfOwnedInstalledIdentityResultV2.Refused -> selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                    }
                } finally { bindingBody.fill(0) }
                SelfOwnedNativeMaterialView(
                    source.coordinates, source.installedTarget, source.preparationBody.branchName, source.protection,
                    fingerprint, digest, storageSecurity, state.newCeremoniesAllowed && !owner.ceremoniesDenied.get(),
                )
            }
        }
    }

    private fun storageKeySecurity(value: SelfOwnedNativeSecurityV1): SelfOwnedStorageKeySecurity = when (value) {
        SelfOwnedNativeSecurityV1.SOFTWARE -> SelfOwnedStorageKeySecurity.SOFTWARE
        SelfOwnedNativeSecurityV1.TRUSTED_ENVIRONMENT -> SelfOwnedStorageKeySecurity.TRUSTED_ENVIRONMENT
        SelfOwnedNativeSecurityV1.STRONGBOX -> SelfOwnedStorageKeySecurity.STRONGBOX
        SelfOwnedNativeSecurityV1.HARDWARE_KIND_UNSPECIFIED -> SelfOwnedStorageKeySecurity.HARDWARE_KIND_UNSPECIFIED
    }
}
