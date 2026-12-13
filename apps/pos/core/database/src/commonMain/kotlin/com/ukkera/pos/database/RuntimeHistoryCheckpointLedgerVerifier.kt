package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Inert DATA summary returned after a complete bounded settled-checkpoint ledger verification
 * and native post-close reobservation. This is NOT a [RoomOriginalHistoryAdmission] and never
 * enables shortened RUN admission or bypasses the full audited startup scan.
 */
internal data class RuntimeHistoryVerifiedCheckpointLedgers(
    val originalRecordDigest: PayloadDigest,
    val settledHead: NativeHistoryRecordedHeadV2,
    val stateRoot: RuntimeStateTreeRootV1,
    val employeeEnrollmentSequences: List<Long>,
    val employeePolicyActivationSequences: List<Long>,
    val deviceAdmissionSequences: List<Long>,
    val businessPublicationSequences: List<Long>,
    val hasCompanyLedgerContainer: Boolean,
    val receiptMembership: RuntimeRetailCustomerReceiptMembershipAuthority.CheckpointRoot? = null,
    val hasPurchasingOrders: Boolean = false,
    val hasStockActivation: Boolean = false,
)

/**
 * Source-fixed bounded settled-checkpoint verifier for the four external company ledgers
 * (employee enrollment, policy activation, device admission and business publication).
 *
 * Consumes ONLY [SelfOwnedNativeHistoryCheckpointReadSession] and its separately named
 * [SelfOwnedNativeHistoryCheckpointReadClosed] read-close evidence. Never sets exhaustive
 * [SelfOwnedNativeHistoryReadClosed.completeTraversal], never opens a scratch workspace or
 * receipt index, and never admits Room.
 */
internal object RuntimeHistoryCheckpointLedgerVerifier {
    suspend fun verifySettledCheckpoint(
        custody: SelfOwnedNativeHistoryCustody,
        receiptClassifier: RuntimeRetailCustomerReceiptEventClassifier? = null,
    ): RuntimeHistoryVerifiedCheckpointLedgers = custody.runRoomWork(block = {
        custody.recoverOriginalRollbackPager()
        var read: SelfOwnedNativeHistoryCheckpointReadSession? = null
        var closeStarted = false
        try {
            val session = custody.openSettledCheckpointReadOnly()
            read = session
            val verified = verifySession(session, receiptClassifier)
            closeStarted = true
            val closed = withContext(NonCancellable) { session.closeCheckpointRead() }
            val after = custody.reobserveCheckpointReadAfterActualClose(closed)
            check(after.recordDigest == session.original.recordDigest &&
                after.lifetimeId == session.original.lifetimeId &&
                after.record.nativeDatabase == session.original.record.nativeDatabase)
            verified
        } catch (failure: Throwable) {
            withContext(NonCancellable) {
                val unfinished = read
                if (unfinished != null && !closeStarted) {
                    closeStarted = true
                    try { unfinished.closeCheckpointRead() } catch (cleanup: Throwable) {
                        if (cleanup !== failure) failure.addSuppressed(cleanup)
                    }
                }
                try { custody.denyDataUse() } catch (cleanup: Throwable) {
                    if (cleanup !== failure) failure.addSuppressed(cleanup)
                }
            }
            throw failure
        }
    }, discard = { custody.denyDataUse() })

    /** Held bounded checkpoint verification that mints the separately owned native checkpoint
     * delivery token and arms one-shot Room admission without touching [RuntimeHistoryStartup]. */
    internal suspend fun admitSettledCheckpoint(
        custody: SelfOwnedNativeHistoryCustody,
        receiptClassifier: RuntimeRetailCustomerReceiptEventClassifier? = null,
    ): Pair<RuntimeHistoryVerifiedCheckpointLedgers, RoomOriginalHistoryAdmission> =
        checkNotNull(admitSettledCheckpointAs(custody, receiptClassifier, CheckpointAdmissionLane.HELD))

    /**
     * HELD internal settled-checkpoint retail cashier preview. The identical bounded read,
     * exact verification, actual watched close, native all-ledger reobservation and one-shot
     * delivery as [admitSettledCheckpoint], with the installed receipt classifier REQUIRED and
     * its checkpoint-root membership required before the native preview admission is armed.
     * Every failure abandons the unconsumed delivery and denies data use; nothing falls back to
     * the full audit, a raw read or the held lane.
     */
    internal suspend fun admitSettledCheckpointForRetailCashierPreview(
        custody: SelfOwnedNativeHistoryCustody,
        receiptClassifier: RuntimeRetailCustomerReceiptEventClassifier,
    ): Pair<RuntimeHistoryVerifiedCheckpointLedgers, RoomOriginalHistoryAdmission> =
        checkNotNull(admitSettledCheckpointAs(custody, receiptClassifier, CheckpointAdmissionLane.RETAIL_CASHIER_PREVIEW))

    /**
     * Qualified O(1) settled-checkpoint operational admission for clean settled RUN stores.
     * Verifies schema census, boundary, state-tree root, all 4 external company ledgers,
     * receipt membership, actual watched close, and native all-ledger reobservation.
     *
     * Returns `null` ONLY after a clean authenticated observation that the store contains
     * purchasing-order aggregate history (`local.purchasing.order`), which requires the full
     * audit scan for finite-approval held-source classification (#279 FPH-010). Any schema,
     * boundary, root, ledger, or cryptographic failure fails closed immediately.
     */
    internal suspend fun tryAdmitSettledCheckpointForOperational(
        custody: SelfOwnedNativeHistoryCustody,
        receiptClassifier: RuntimeRetailCustomerReceiptEventClassifier,
    ): Pair<RuntimeHistoryVerifiedCheckpointLedgers, RoomOriginalHistoryAdmission>? =
        admitSettledCheckpointAs(custody, receiptClassifier, CheckpointAdmissionLane.OPERATIONAL)

    private enum class CheckpointAdmissionLane { HELD, RETAIL_CASHIER_PREVIEW, OPERATIONAL }

    private suspend fun admitSettledCheckpointAs(
        custody: SelfOwnedNativeHistoryCustody,
        receiptClassifier: RuntimeRetailCustomerReceiptEventClassifier?,
        lane: CheckpointAdmissionLane,
    ): Pair<RuntimeHistoryVerifiedCheckpointLedgers, RoomOriginalHistoryAdmission>? = custody.runRoomWork(block = {
        custody.recoverOriginalRollbackPager()
        var read: SelfOwnedNativeHistoryCheckpointReadSession? = null
        var closeStarted = false
        var delivered: SelfOwnedNativeCheckpointReadDelivery? = null
        var admitted = false
        try {
            val session = custody.openSettledCheckpointReadOnly()
            read = session
            val verified = verifySession(session, receiptClassifier,
                requireFoundingCohost = lane == CheckpointAdmissionLane.RETAIL_CASHIER_PREVIEW)
            closeStarted = true
            val closed = withContext(NonCancellable) { session.closeCheckpointRead() }
            if (lane == CheckpointAdmissionLane.OPERATIONAL && (verified.hasPurchasingOrders || !verified.hasStockActivation)) {
                val after = custody.reobserveCheckpointReadAfterActualClose(closed)
                check(after.recordDigest == session.original.recordDigest &&
                    after.lifetimeId == session.original.lifetimeId &&
                    after.record.nativeDatabase == session.original.record.nativeDatabase)
                return@runRoomWork null
            }
            val delivery = custody.reobserveCheckpointReadForAdmissionAfterActualClose(closed)
            delivered = delivery
            val after = delivery.original
            check(after.recordDigest == session.original.recordDigest &&
                after.lifetimeId == session.original.lifetimeId &&
                after.record.nativeDatabase == session.original.record.nativeDatabase)
            val admission = when (lane) {
                CheckpointAdmissionLane.HELD -> RoomOriginalHistoryAdmission.afterSettledCheckpointVerification(verified, delivery)
                    .also { custody.admitOriginalRoomAfterSettledCheckpointRead(delivery) }
                CheckpointAdmissionLane.RETAIL_CASHIER_PREVIEW -> {
                    checkNotNull(receiptClassifier)
                    RoomOriginalHistoryAdmission.afterSettledCheckpointVerificationForRetailCashierPreview(verified, delivery)
                        .also {
                            check(it.retailCashierPreview && it.permitsOperationalOpen && it.checkpointAdmitted)
                            custody.admitOriginalRoomAfterSettledCheckpointReadForRetailCashierPreview(delivery)
                        }
                }
                CheckpointAdmissionLane.OPERATIONAL -> {
                    checkNotNull(receiptClassifier)
                    RoomOriginalHistoryAdmission.afterSettledCheckpointVerificationForOperational(verified, delivery)
                        .also {
                            check(!it.retailCashierPreview && it.permitsOperationalOpen && it.checkpointAdmitted)
                            custody.admitOriginalRoomAfterSettledCheckpointReadForOperational(delivery)
                        }
                }
            }
            admitted = true
            verified to admission
        } catch (failure: Throwable) {
            withContext(NonCancellable) {
                val unfinished = read
                if (unfinished != null && !closeStarted) {
                    closeStarted = true
                    try { unfinished.closeCheckpointRead() } catch (cleanup: Throwable) {
                        if (cleanup !== failure) failure.addSuppressed(cleanup)
                    }
                }
                val unconsumed = delivered
                if (unconsumed != null && !admitted) {
                    try { custody.abandonCheckpointReadDelivery(unconsumed) } catch (cleanup: Throwable) {
                        if (cleanup !== failure) failure.addSuppressed(cleanup)
                    }
                }
                try { custody.denyDataUse() } catch (cleanup: Throwable) {
                    if (cleanup !== failure) failure.addSuppressed(cleanup)
                }
            }
            throw failure
        }
    }, discard = { custody.denyDataUse() })

    internal suspend fun verifySession(
        session: SelfOwnedNativeHistoryCheckpointReadSession,
        receiptClassifier: RuntimeRetailCustomerReceiptEventClassifier? = null,
        requireFoundingCohost: Boolean = false,
    ): RuntimeHistoryVerifiedCheckpointLedgers {
        val original = session.original
        val native = original.record
        val allocation = native.allocation
        val coordinates = allocation.coordinates
        val scope = coordinates.scope
        val scopeKey = scope.storageKey()
        val definition = requireNotNull(native.definition)
        val parent = requireNotNull(native.parent)
        val firstChild = requireNotNull(native.firstChild)
        val authorityEpoch = definition.definition.authorityEpoch.value

        historyShapeV2(native.nativeDatabase != null && native.pending == null &&
            native.issuerAcknowledgement != null &&
            native.attempt?.phase == NativeHistoryAttemptPhaseV2.COMPLETED &&
            firstChild.originalAllocationDigest == allocation.digest &&
            firstChild.definitionDigest == definition.definitionDigest)

        val employees = session.employeeEnrollments
        val policies = session.employeePolicyActivations
        val admissions = session.deviceAdmissions
        val publications = session.businessPublicationObservations

        historyShapeV2((session.hasEmployeeSeedTraversal || employees.isEmpty()) &&
            (session.hasEmployeePolicyHistoryTraversal || policies.isEmpty()) &&
            (session.hasDeviceAdmissionHistoryTraversal || admissions.isEmpty()) &&
            (session.hasBusinessPublicationObservationTraversal || publications.isEmpty()))
        historyShapeV2(employees.size <= LocalEmployeeEnrollmentProfileV1.MAXIMUM_ACTIONS &&
            employees.map { it.child.historySequence }.distinct().size == employees.size &&
            employees.map { it.requested.request.targetId }.distinct().size == employees.size)
        for (source in employees) historyShapeV2(source.requested.request.scope == scope &&
            source.requested.request.targetId != coordinates.firstActorId &&
            source.originalCohostDeviceId == coordinates.deviceId &&
            source.child.historySequence in 2L..parent.historySequence)

        historyShapeV2(policies.size <= LocalEmployeePolicyActivationProfileV1.MAXIMUM_ACTIONS &&
            policies.map { it.child.historySequence }.distinct().size == policies.size &&
            policies.map { it.originalActionId }.distinct().size == policies.size)
        for (source in policies) historyShapeV2(source.requested.request.scope == scope &&
            source.child.historySequence in 2L..parent.historySequence &&
            source.child.commandEpoch == authorityEpoch)

        historyShapeV2(admissions.size <= LocalDevicePairingProfileV1.MAXIMUM_ACTIONS &&
            admissions.map { it.child.historySequence }.distinct().size == admissions.size &&
            admissions.map { it.requested.request.requestId }.distinct().size == admissions.size)
        for (source in admissions) historyShapeV2(source.requested.request.scope == scope &&
            source.originalCohostDeviceId == coordinates.deviceId &&
            source.child.historySequence in 2L..parent.historySequence &&
            source.child.commandEpoch == authorityEpoch)

        historyShapeV2(publications.size <= 4096 &&
            publications.map { it.child.historySequence }.distinct().size == publications.size)
        for (source in publications) historyShapeV2(source.scope == scope &&
            source.originalAllocationDigest == allocation.digest &&
            source.child.historySequence in 2L..parent.historySequence)

        val dao = RuntimeHistoryDao(session)
        val schema = RuntimeHistorySchemaCensusV2()
        while (true) {
            currentCoroutineContext().ensureActive()
            val page = dao.schemaPage() ?: break
            historyShapeV2(page.items.isNotEmpty() && page.items.size <= RuntimeHistoryProfileV2.MAX_METADATA_PAGE)
            page.items.forEach(schema::consume)
        }
        schema.finish(original)

        val (root, nodes) = RuntimeHistoryStartup.verifySettledCheckpoint(session)
        if (requireFoundingCohost) {
            historyShapeV2(RuntimeHistoryStateValues.protectedMemberCount(root, nodes, RuntimeHistoryTableV2.ACCOUNT) == 1L &&
                RuntimeHistoryStateValues.protectedMemberCount(root, nodes, RuntimeHistoryTableV2.ADMISSION) == 1L)
        }

        suspend fun requireAnchoredEvent(head: NativeHistoryRecordedHeadV2) {
            historyShapeV2(head.historySequence in 2L..parent.historySequence &&
                head.installationGenesisDigest == parent.installationGenesisDigest)
            if (head.historySequence == parent.historySequence) {
                historyShapeV2(head.historyDigest == parent.historyDigest)
            } else {
                val proof = RuntimeStateTreeV1.get(root, RuntimeHistoryStateValues.eventKey(head.historySequence), nodes)
                historyShapeV2(proof is RuntimeStateTreePointResultV1.Present &&
                    historyUtf8V2(proof.entry.unsafeValue()) == head.historyDigest.value)
            }
        }
        for (source in employees) requireAnchoredEvent(source.child)
        for (source in policies) requireAnchoredEvent(source.child)
        for (source in admissions) requireAnchoredEvent(source.child)
        for (source in publications) requireAnchoredEvent(source.child)

        if (session.hasEmployeeSeedTraversal) {
            verifyEmployeeEnrollments(dao, coordinates, scope, scopeKey, employees)
        }
        if (session.hasEmployeePolicyHistoryTraversal) {
            verifyPolicyActivations(dao, coordinates, scope, scopeKey, policies)
        }
        if (session.hasDeviceAdmissionHistoryTraversal) {
            verifyDeviceAdmissions(dao, coordinates, scope, scopeKey, admissions)
        }
        if (session.hasBusinessPublicationObservationTraversal) {
            verifyBusinessPublications(dao, scope, allocation.digest, publications)
        }
        historyShapeV2(dao.next() == null)

        val hasCompanyContainer = session.hasEmployeeSeedTraversal ||
            session.hasEmployeePolicyHistoryTraversal ||
            session.hasDeviceAdmissionHistoryTraversal ||
            session.hasBusinessPublicationObservationTraversal
        val hasPurchasingOrders = RuntimeStateTreeV1.get(
            root,
            RuntimeHistoryStateValues.aggregateKindSpanKey("local.purchasing.order"),
            nodes,
        ) is RuntimeStateTreePointResultV1.Present
        val hasStockActivation = RuntimeStateTreeV1.get(
            root,
            RuntimeHistoryStateValues.aggregateKindSpanKey(StockRelationalKindsV2.ACTIVATION),
            nodes,
        ) is RuntimeStateTreePointResultV1.Present
        return RuntimeHistoryVerifiedCheckpointLedgers(
            originalRecordDigest = original.recordDigest,
            settledHead = parent,
            stateRoot = root,
            employeeEnrollmentSequences = employees.map { it.child.historySequence },
            employeePolicyActivationSequences = policies.map { it.child.historySequence },
            deviceAdmissionSequences = admissions.map { it.child.historySequence },
            businessPublicationSequences = publications.map { it.child.historySequence },
            hasCompanyLedgerContainer = hasCompanyContainer,
            receiptMembership = receiptClassifier?.let {
                RuntimeRetailCustomerReceiptMembershipAuthority.CheckpointRoot.verifySettledProfile(session, root, nodes, it)
            },
            hasPurchasingOrders = hasPurchasingOrders,
            hasStockActivation = hasStockActivation,
        )
    }

    private suspend fun verifyEmployeeEnrollments(
        dao: RuntimeHistoryDao,
        coordinates: SelfOwnedAllocationCoordinatesV1,
        scope: BranchScope,
        scopeKey: String,
        sources: List<NativeEmployeeEnrollmentHistorySource>,
    ) {
        for (source in sources) {
            val eventRow = consumePhysicalRow(dao, NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENTS, RuntimeHistoryTableV2.EVENT) {
                it.event()
            }
            val header = try { eventRow.checkedHeader() } catch (failure: Throwable) { eventRow.header.fill(0); throw failure }
            val stream = RuntimeHistoryEventStreamV2(header)
            val capsule = RuntimeHistoryCapsule(header)
            try {
                historyShapeV2(eventRow.sequence == source.child.historySequence &&
                    eventRow.eventDigest == source.child.historyDigest.value &&
                    header.sequence == eventRow.sequence && header.transactionId == source.frameId &&
                    header.purpose == RuntimeWritePurposeV2.PROVISIONING &&
                    header.changeCount == source.evidence.images.size &&
                    header.parentKind == RuntimeHistoryParentKindV2.RECORDED_EVENT.tag &&
                    header.parentSequence == source.preparationParent.historySequence &&
                    header.parentDigest == source.preparationParent.historyDigest &&
                    recordedHead(header, PayloadDigest(eventRow.eventDigest)) == source.child)
                val requested = source.requested
                val actor = requested.request.targetId
                var accountSeen = false
                var policySeen = false
                var configSeen = false
                var eventSeen = false
                val throttles = linkedSetOf<ThrottleKey>()
                var mutations = 0
                while (true) {
                    val item = requireNext(dao)
                    try {
                        if (item is RuntimeHistoryReadItem.Boundary) {
                            requireGroupEnd(item, NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENT_MUTATIONS, RuntimeHistoryTableV2.ROW_VERSION)
                            break
                        }
                        val row = item as? RuntimeHistoryReadItem.Row ?: malformed()
                        historyShapeV2(row.metadata.pass == NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENT_MUTATIONS &&
                            row.metadata.kind == NativeHistoryRowKindV2.PHYSICAL &&
                            row.metadata.table == RuntimeHistoryTableV2.ROW_VERSION &&
                            mutations < header.changeCount)
                        val version = row.row.version()
                        try {
                            val expected = source.evidence.images[mutations]
                            requireEmployeeMutation(scope, version, expected, mutations)
                            stream.appendMutation(version)
                            verifyProtectedImageAndPlaintext(
                                dao = dao,
                                pass = NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENT_IMAGE,
                                version = version,
                                expectedRevision = Revision(0),
                                coordinates = coordinates,
                                scope = scope,
                                scopeKey = scopeKey,
                            ) { binding, bytes, decoded ->
                                historyShapeV2(expected.matchesHistoryBinding(binding, scope) &&
                                    sha256(bytes) == expected.plaintextDigest)
                                when (decoded) {
                                    is ProtectedLocalAccount -> {
                                        val state = decoded.state
                                        historyShapeV2(!accountSeen && expected.table == ProtectedLocalTable.ACCOUNT &&
                                            state.scope == scope && state.actorId == actor &&
                                            state.enabled && state.revision == Revision(0) &&
                                            state.generation == SessionGeneration(0) && state.sessions.isEmpty() &&
                                            decoded.credentialRevision == Revision(0) &&
                                            requested.credentialWasProvided == (decoded.credential != null))
                                        accountSeen = true
                                    }
                                    is ActivatedLocalPolicy -> {
                                        historyShapeV2(!policySeen && decoded.scope == scope &&
                                            decoded.actorId == actor && decoded.revision == Revision(0))
                                        val retained = requested.copyCanonicalPolicy()
                                        val semantic = LocalEffectivePolicyCodec.encodePolicy(requested.definition.policy)
                                        try { historyShapeV2(bytes.contentEquals(retained) && bytes.contentEquals(semantic)) }
                                        finally { retained.fill(0); semantic.fill(0) }
                                        policySeen = true
                                    }
                                    is LocalAuthConfiguration -> {
                                        historyShapeV2(!configSeen && decoded.scope == scope &&
                                            decoded.actorId == actor && decoded.revision == Revision(0) &&
                                            decoded.login == requested.definition.login &&
                                            decoded.tokens == requested.definition.tokenPolicy &&
                                            decoded.tokens.canStartAt(source.evidence.eventAt))
                                        val retained = requested.copyCanonicalConfiguration()
                                        val semantic = LocalAuthenticationCodec.encodeConfiguration(
                                            LocalAuthConfiguration(scope, actor, Revision(0),
                                                requested.definition.login, requested.definition.tokenPolicy))
                                        try { historyShapeV2(bytes.contentEquals(retained) && bytes.contentEquals(semantic)) }
                                        finally { retained.fill(0); semantic.fill(0) }
                                        configSeen = true
                                    }
                                    is PersistentThrottleState -> {
                                        val dimension = if (expected.dimension == "account") ThrottleDimension.Account
                                        else ThrottleDimension.Device(DomainId(expected.dimension.removePrefix("device:")))
                                        val key = ThrottleKey(scope, actor, dimension)
                                        historyShapeV2(expected.table == ProtectedLocalTable.THROTTLE &&
                                            decoded == PersistentThrottleState(key, Revision(0), 0, source.evidence.eventAt, 0, null) &&
                                            throttles.add(key))
                                    }
                                    is LocalAuthEvent -> {
                                        historyShapeV2(!eventSeen && decoded.scope == scope &&
                                            decoded.eventId == requested.request.requestId &&
                                            decoded.kind == LocalAuthEventKind.ACCOUNT_PROVISIONED &&
                                            decoded.targetId == actor && decoded.operatorId == null &&
                                            decoded.sessionId == null && decoded.accountRevision == Revision(0) &&
                                            decoded.at == source.evidence.eventAt &&
                                            decoded.contentDigest == requested.request.contentDigest)
                                        eventSeen = true
                                    }
                                    else -> malformed()
                                }
                            }
                            mutations++
                        } finally { version.key.fill(0) }
                    } finally { item.clear() }
                }
                historyShapeV2(mutations == header.changeCount && accountSeen && policySeen && configSeen &&
                    eventSeen && throttles.size == requested.admissions.size + 1)
                val actualAdmissions = requested.admissions.map {
                    it.deviceId to digest(ProtectedLocalSecurityCodec.encodeAdmission(it))
                }
                historyShapeV2(actualAdmissions == source.evidence.admissionDigests &&
                    requested.admissions.filter { it.admitted }.map { it.deviceId }.toSet() == requested.definition.admittedDeviceIds &&
                    requested.admissions.single { it.deviceId == source.originalCohostDeviceId }.admitted)

                consumeChunksAndVerifyCommitment(
                    dao = dao,
                    chunkPass = NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENT_CHUNKS,
                    stream = stream,
                    capsule = capsule,
                    expectedDigest = source.child.historyDigest,
                    expectedEncodedBytes = eventRow.encodedBytes,
                ) { intent ->
                    val request = requested.request
                    historyShapeV2(intent.purposeTag == RuntimeWritePurposeV2.PROVISIONING.tag &&
                        intent.originalRequestId == request.requestId &&
                        intent.originalRequestDigest == request.contentDigest &&
                        intent.originalActorId == null && intent.originalOperationId == null &&
                        intent.resources.isEmpty() && sha256(capsule.intent) == source.originalIntentDigest)
                    val dependencies = localEmployeeEnrollmentDependenciesV1(source.evidence)
                    val facts = source.evidence.copyWireBytes()
                    try { historyShapeV2(dependencies.contentEquals(capsule.dependencies) && facts.contentEquals(capsule.facts)) }
                    finally { dependencies.fill(0); facts.fill(0) }
                }
                consumeGroupEnd(dao, NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENTS, RuntimeHistoryTableV2.EVENT)
            } finally {
                eventRow.header.fill(0)
                capsule.clear()
                stream.clear()
            }
        }
        consumePassEnd(dao, NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENTS, RuntimeHistoryTableV2.EVENT)
    }

    private suspend fun verifyPolicyActivations(
        dao: RuntimeHistoryDao,
        coordinates: SelfOwnedAllocationCoordinatesV1,
        scope: BranchScope,
        scopeKey: String,
        sources: List<NativeEmployeePolicyActivationHistorySource>,
    ) {
        for (source in sources) {
            val eventRow = consumePhysicalRow(dao, NativeHistoryReadPassV2.CHECKPOINT_POLICY_ACTIVATIONS, RuntimeHistoryTableV2.EVENT) {
                it.event()
            }
            val header = try { eventRow.checkedHeader() } catch (failure: Throwable) { eventRow.header.fill(0); throw failure }
            val stream = RuntimeHistoryEventStreamV2(header)
            val capsule = RuntimeHistoryCapsule(header)
            val retainedVersions = mutableListOf<RuntimeHistoryRowVersionRowV2>()
            try {
                historyShapeV2(eventRow.sequence == source.child.historySequence &&
                    eventRow.eventDigest == source.child.historyDigest.value &&
                    header.sequence == eventRow.sequence && header.transactionId == source.frameId &&
                    header.purpose == RuntimeWritePurposeV2.PROVISIONING &&
                    header.changeCount == source.evidence.images.size &&
                    header.parentKind == RuntimeHistoryParentKindV2.RECORDED_EVENT.tag &&
                    header.parentSequence == source.preparationParent.historySequence &&
                    header.parentDigest == source.preparationParent.historyDigest &&
                    recordedHead(header, PayloadDigest(eventRow.eventDigest)) == source.child)

                while (true) {
                    val item = requireNext(dao)
                    try {
                        if (item is RuntimeHistoryReadItem.Boundary) {
                            requireGroupEnd(item, NativeHistoryReadPassV2.CHECKPOINT_POLICY_ACTIVATION_MUTATIONS, RuntimeHistoryTableV2.ROW_VERSION)
                            break
                        }
                        val row = item as? RuntimeHistoryReadItem.Row ?: malformed()
                        historyShapeV2(row.metadata.pass == NativeHistoryReadPassV2.CHECKPOINT_POLICY_ACTIVATION_MUTATIONS &&
                            row.metadata.kind == NativeHistoryRowKindV2.PHYSICAL &&
                            row.metadata.table == RuntimeHistoryTableV2.ROW_VERSION &&
                            retainedVersions.size < header.changeCount)
                        val version = row.row.version()
                        try {
                            requirePolicyMutation(scope, version, source.evidence.images[retainedVersions.size], retainedVersions.size)
                            stream.appendMutation(version)
                            retainedVersions += version.copy(key = version.key.copyOf())
                        } finally { version.key.fill(0) }
                    } finally { item.clear() }
                }
                historyShapeV2(retainedVersions.size == header.changeCount)

                var lineageCount = 0
                while (true) {
                    val item = requireNext(dao)
                    try {
                        if (item is RuntimeHistoryReadItem.Boundary) {
                            requireGroupEnd(item, NativeHistoryReadPassV2.CHECKPOINT_POLICY_ACTIVATION_LINEAGE, RuntimeHistoryTableV2.ROW_VERSION)
                            break
                        }
                        val row = item as? RuntimeHistoryReadItem.Row ?: malformed()
                        historyShapeV2(row.metadata.pass == NativeHistoryReadPassV2.CHECKPOINT_POLICY_ACTIVATION_LINEAGE &&
                            row.metadata.kind == NativeHistoryRowKindV2.PHYSICAL &&
                            row.metadata.table == RuntimeHistoryTableV2.ROW_VERSION &&
                            lineageCount < retainedVersions.size)
                        val version = row.row.version()
                        try {
                            requireSameVersion(version, retainedVersions[lineageCount])
                            val expected = source.evidence.images[lineageCount]
                            verifyProtectedImageAndPlaintext(
                                dao = dao,
                                pass = NativeHistoryReadPassV2.CHECKPOINT_POLICY_ACTIVATION_IMAGE,
                                version = version,
                                expectedRevision = expected.revision,
                                coordinates = coordinates,
                                scope = scope,
                                scopeKey = scopeKey,
                            ) { binding, bytes, decoded ->
                                historyShapeV2(binding.key.scope == scope && binding.key.table == expected.table &&
                                    binding.key.recordId == expected.recordId && binding.revision == expected.revision &&
                                    sha256(bytes) == expected.plaintextDigest)
                                when (expected.table) {
                                    ProtectedLocalTable.EFFECTIVE_POLICY -> {
                                        historyShapeV2(decoded is ActivatedLocalPolicy)
                                        val retained = source.requested.copyCanonicalPolicy()
                                        val semantic = LocalEffectivePolicyCodec.encodePolicy(source.requested.nextPolicy)
                                        try { historyShapeV2(bytes.contentEquals(retained) && bytes.contentEquals(semantic)) }
                                        finally { retained.fill(0); semantic.fill(0) }
                                    }
                                    ProtectedLocalTable.ACCOUNT -> historyShapeV2(decoded is ProtectedLocalAccount)
                                    ProtectedLocalTable.AUTH_EVENT -> {
                                        val request = source.requested.request
                                        val event = LocalAuthEvent(scope, request.requestId, LocalAuthEventKind.POLICY_ACTIVATED,
                                            request.targetId, null, null, source.evidence.afterAccountRevision,
                                            source.evidence.eventAt, request.contentDigest)
                                        requireRuntimePolicyActivationAuditValue(event, bytes, decoded)
                                    }
                                    else -> malformed()
                                }
                            }
                            lineageCount++
                        } finally { version.key.fill(0) }
                    } finally { item.clear() }
                }
                historyShapeV2(lineageCount == retainedVersions.size)

                consumeChunksAndVerifyCommitment(
                    dao = dao,
                    chunkPass = NativeHistoryReadPassV2.CHECKPOINT_POLICY_ACTIVATION_CHUNKS,
                    stream = stream,
                    capsule = capsule,
                    expectedDigest = source.child.historyDigest,
                    expectedEncodedBytes = eventRow.encodedBytes,
                ) { intent ->
                    val request = source.requested.request
                    historyShapeV2(intent.purposeTag == RuntimeWritePurposeV2.PROVISIONING.tag &&
                        intent.originalRequestId == request.requestId &&
                        intent.originalRequestDigest == request.contentDigest &&
                        intent.originalOperationId == null && intent.originalActorId == null &&
                        intent.resources.isEmpty() && sha256(capsule.intent) == source.originalIntentDigest)
                    val dependencies = localEmployeePolicyActivationDependenciesV1(source.evidence)
                    val facts = source.evidence.copyWireBytes()
                    try { historyShapeV2(dependencies.contentEquals(capsule.dependencies) && facts.contentEquals(capsule.facts)) }
                    finally { dependencies.fill(0); facts.fill(0) }
                }
                consumeGroupEnd(dao, NativeHistoryReadPassV2.CHECKPOINT_POLICY_ACTIVATIONS, RuntimeHistoryTableV2.EVENT)
            } finally {
                retainedVersions.forEach { it.key.fill(0) }
                retainedVersions.clear()
                eventRow.header.fill(0)
                capsule.clear()
                stream.clear()
            }
        }
        consumePassEnd(dao, NativeHistoryReadPassV2.CHECKPOINT_POLICY_ACTIVATIONS, RuntimeHistoryTableV2.EVENT)
    }

    private suspend fun verifyDeviceAdmissions(
        dao: RuntimeHistoryDao,
        coordinates: SelfOwnedAllocationCoordinatesV1,
        scope: BranchScope,
        scopeKey: String,
        sources: List<NativeDeviceAdmissionHistorySource>,
    ) {
        for (source in sources) {
            val eventRow = consumePhysicalRow(dao, NativeHistoryReadPassV2.CHECKPOINT_DEVICE_ADMISSIONS, RuntimeHistoryTableV2.EVENT) {
                it.event()
            }
            val header = try { eventRow.checkedHeader() } catch (failure: Throwable) { eventRow.header.fill(0); throw failure }
            val stream = RuntimeHistoryEventStreamV2(header)
            val capsule = RuntimeHistoryCapsule(header)
            val retainedVersions = mutableListOf<RuntimeHistoryRowVersionRowV2>()
            try {
                historyShapeV2(eventRow.sequence == source.child.historySequence &&
                    eventRow.eventDigest == source.child.historyDigest.value &&
                    header.sequence == eventRow.sequence && header.transactionId == source.frameId &&
                    header.purpose == RuntimeWritePurposeV2.PROVISIONING &&
                    header.changeCount == source.evidence.images.size &&
                    header.parentKind == RuntimeHistoryParentKindV2.RECORDED_EVENT.tag &&
                    header.parentSequence == source.preparationParent.historySequence &&
                    header.parentDigest == source.preparationParent.historyDigest &&
                    recordedHead(header, PayloadDigest(eventRow.eventDigest)) == source.child)
                requireDeviceAdmissionLiteralEffects(coordinates, scope, source)

                while (true) {
                    val item = requireNext(dao)
                    try {
                        if (item is RuntimeHistoryReadItem.Boundary) {
                            requireGroupEnd(item, NativeHistoryReadPassV2.CHECKPOINT_DEVICE_ADMISSION_MUTATIONS, RuntimeHistoryTableV2.ROW_VERSION)
                            break
                        }
                        val row = item as? RuntimeHistoryReadItem.Row ?: malformed()
                        historyShapeV2(row.metadata.pass == NativeHistoryReadPassV2.CHECKPOINT_DEVICE_ADMISSION_MUTATIONS &&
                            row.metadata.kind == NativeHistoryRowKindV2.PHYSICAL &&
                            row.metadata.table == RuntimeHistoryTableV2.ROW_VERSION &&
                            retainedVersions.size < header.changeCount)
                        val version = row.row.version()
                        try {
                            requireDeviceAdmissionMutation(scope, version, source.evidence.images[retainedVersions.size], retainedVersions.size)
                            stream.appendMutation(version)
                            retainedVersions += version.copy(key = version.key.copyOf())
                        } finally { version.key.fill(0) }
                    } finally { item.clear() }
                }
                historyShapeV2(retainedVersions.size == header.changeCount)

                var lineageCount = 0
                while (true) {
                    val item = requireNext(dao)
                    try {
                        if (item is RuntimeHistoryReadItem.Boundary) {
                            requireGroupEnd(item, NativeHistoryReadPassV2.CHECKPOINT_DEVICE_ADMISSION_LINEAGE, RuntimeHistoryTableV2.ROW_VERSION)
                            break
                        }
                        val row = item as? RuntimeHistoryReadItem.Row ?: malformed()
                        historyShapeV2(row.metadata.pass == NativeHistoryReadPassV2.CHECKPOINT_DEVICE_ADMISSION_LINEAGE &&
                            row.metadata.kind == NativeHistoryRowKindV2.PHYSICAL &&
                            row.metadata.table == RuntimeHistoryTableV2.ROW_VERSION &&
                            lineageCount < retainedVersions.size)
                        val version = row.row.version()
                        try {
                            requireSameVersion(version, retainedVersions[lineageCount])
                            val expected = source.evidence.images[lineageCount]
                            verifyProtectedImageAndPlaintext(
                                dao = dao,
                                pass = NativeHistoryReadPassV2.CHECKPOINT_DEVICE_ADMISSION_IMAGE,
                                version = version,
                                expectedRevision = expected.revision,
                                coordinates = coordinates,
                                scope = scope,
                                scopeKey = scopeKey,
                            ) { binding, bytes, decoded ->
                                historyShapeV2(expected.matchesHistoryBinding(binding, scope) &&
                                    sha256(bytes) == expected.plaintextDigest)
                                val semantic = when (expected.table) {
                                    ProtectedLocalTable.ADMISSION -> {
                                        historyShapeV2(decoded is LocalDeviceAdmission)
                                        source.requested.copyCanonicalServiceAdmission()
                                    }
                                    ProtectedLocalTable.THROTTLE -> {
                                        val state = freshAdmissionThrottle(scope, source, expected.recordId)
                                        historyShapeV2(decoded == state)
                                        ProtectedLocalSecurityCodec.encodeThrottle(state)
                                    }
                                    ProtectedLocalTable.AUTH_EVENT -> {
                                        val event = admissionAuthEvent(scope, source)
                                        historyShapeV2(decoded is LocalAuthEvent)
                                        LocalAuthenticationCodec.encodeEvent(event)
                                    }
                                    else -> malformed()
                                }
                                try { historyShapeV2(bytes.contentEquals(semantic)) } finally { semantic.fill(0) }
                            }
                            lineageCount++
                        } finally { version.key.fill(0) }
                    } finally { item.clear() }
                }
                historyShapeV2(lineageCount == retainedVersions.size)

                consumeChunksAndVerifyCommitment(
                    dao = dao,
                    chunkPass = NativeHistoryReadPassV2.CHECKPOINT_DEVICE_ADMISSION_CHUNKS,
                    stream = stream,
                    capsule = capsule,
                    expectedDigest = source.child.historyDigest,
                    expectedEncodedBytes = eventRow.encodedBytes,
                ) { intent ->
                    val request = source.requested.request
                    historyShapeV2(intent.purposeTag == RuntimeWritePurposeV2.PROVISIONING.tag &&
                        intent.originalRequestId == request.requestId &&
                        intent.originalRequestDigest == request.contentDigest &&
                        intent.originalOperationId == null && intent.originalActorId == null &&
                        intent.resources.isEmpty() && sha256(capsule.intent) == source.originalIntentDigest)
                    val dependencies = localNativeDeviceAdmissionDependencies(source.evidence)
                    val facts = source.evidence.copyWireBytes()
                    try { historyShapeV2(dependencies.contentEquals(capsule.dependencies) && facts.contentEquals(capsule.facts)) }
                    finally { dependencies.fill(0); facts.fill(0) }
                }
                consumeGroupEnd(dao, NativeHistoryReadPassV2.CHECKPOINT_DEVICE_ADMISSIONS, RuntimeHistoryTableV2.EVENT)
            } finally {
                retainedVersions.forEach { it.key.fill(0) }
                retainedVersions.clear()
                eventRow.header.fill(0)
                capsule.clear()
                stream.clear()
            }
        }
        consumePassEnd(dao, NativeHistoryReadPassV2.CHECKPOINT_DEVICE_ADMISSIONS, RuntimeHistoryTableV2.EVENT)
    }

    private suspend fun verifyBusinessPublications(
        dao: RuntimeHistoryDao,
        scope: BranchScope,
        allocationDigest: PayloadDigest,
        sources: List<NativeCompanyBusinessPublicationHistorySource>,
    ) {
        for (source in sources) {
            val eventRow = consumePhysicalRow(dao, NativeHistoryReadPassV2.CHECKPOINT_BUSINESS_PUBLICATIONS, RuntimeHistoryTableV2.EVENT) {
                it.event()
            }
            val header = try { eventRow.checkedHeader() } catch (failure: Throwable) { eventRow.header.fill(0); throw failure }
            val stream = RuntimeHistoryEventStreamV2(header)
            val capsule = RuntimeHistoryCapsule(header)
            try {
                historyShapeV2(eventRow.sequence == source.child.historySequence &&
                    eventRow.eventDigest == source.child.historyDigest.value &&
                    header.sequence == eventRow.sequence && header.transactionId == source.frameId &&
                    header.purpose.tag == source.purposeTag &&
                    header.originalAllocationDigest == source.originalAllocationDigest &&
                    header.originalAllocationDigest == allocationDigest &&
                    header.parentKind == RuntimeHistoryParentKindV2.RECORDED_EVENT.tag &&
                    header.parentSequence == source.preparationParent.historySequence &&
                    header.parentDigest == source.preparationParent.historyDigest &&
                    header.intentDigest == source.originalIntentDigest &&
                    header.dependencyDigest == source.dependenciesDigest &&
                    recordedHead(header, PayloadDigest(eventRow.eventDigest)) == source.child)

                var mutations = 0
                while (true) {
                    val item = requireNext(dao)
                    try {
                        if (item is RuntimeHistoryReadItem.Boundary) {
                            requireGroupEnd(item, NativeHistoryReadPassV2.CHECKPOINT_BUSINESS_PUBLICATION_MUTATIONS, RuntimeHistoryTableV2.ROW_VERSION)
                            break
                        }
                        val row = item as? RuntimeHistoryReadItem.Row ?: malformed()
                        historyShapeV2(row.metadata.pass == NativeHistoryReadPassV2.CHECKPOINT_BUSINESS_PUBLICATION_MUTATIONS &&
                            row.metadata.kind == NativeHistoryRowKindV2.PHYSICAL &&
                            row.metadata.table == RuntimeHistoryTableV2.ROW_VERSION &&
                            mutations < header.changeCount)
                        val version = row.row.version()
                        try {
                            historyShapeV2(version.sequence == header.sequence && version.ordinal == mutations)
                            stream.appendMutation(version)
                            mutations++
                        } finally { version.key.fill(0) }
                    } finally { item.clear() }
                }
                historyShapeV2(mutations == header.changeCount)

                consumeChunksAndVerifyCommitment(
                    dao = dao,
                    chunkPass = NativeHistoryReadPassV2.CHECKPOINT_BUSINESS_PUBLICATION_CHUNKS,
                    stream = stream,
                    capsule = capsule,
                    expectedDigest = source.child.historyDigest,
                    expectedEncodedBytes = eventRow.encodedBytes,
                ) { intent ->
                    historyShapeV2(sha256(capsule.intent) == source.originalIntentDigest)
                    source.requireOriginalIntent(intent)
                    source.requireOriginalDependencies(capsule.dependencies)
                }
                consumeGroupEnd(dao, NativeHistoryReadPassV2.CHECKPOINT_BUSINESS_PUBLICATIONS, RuntimeHistoryTableV2.EVENT)
                // Native Stream completes observeOriginalEvent() and requireActualTraversal()
                // before emitting GROUP_END; verify observed snapshot after that boundary.
                historyShapeV2(source.hasActualOriginalEvent && source.snapshot.company == scope.company())
            } finally {
                eventRow.header.fill(0)
                capsule.clear()
                stream.clear()
            }
        }
        consumePassEnd(dao, NativeHistoryReadPassV2.CHECKPOINT_BUSINESS_PUBLICATIONS, RuntimeHistoryTableV2.EVENT)
    }

    private suspend fun verifyProtectedImageAndPlaintext(
        dao: RuntimeHistoryDao,
        pass: NativeHistoryReadPassV2,
        version: RuntimeHistoryRowVersionRowV2,
        expectedRevision: Revision,
        coordinates: SelfOwnedAllocationCoordinatesV1,
        scope: BranchScope,
        scopeKey: String,
        verifyPlaintext: (ProtectedLocalBinding, ByteArray, Any) -> Unit,
    ) {
        val expectedTable = RuntimeHistoryTableV2.fromTag(version.tableTag)
        val expectedKind = when (version.afterKind) {
            RuntimeHistoryAfterKindV2.IMAGE.tag -> NativeHistoryRowKindV2.IMAGE
            RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag -> NativeHistoryRowKindV2.PHYSICAL
            else -> malformed()
        }
        val expectedRowId = version.afterRowId ?: malformed()
        val expectedDigest = version.afterDigest ?: malformed()
        val bindingAndLogin: Pair<ProtectedLocalBinding, String?> = run {
            val item = requireNext(dao)
            try {
                val row = item as? RuntimeHistoryReadItem.Row ?: malformed()
                historyShapeV2(row.metadata.pass == pass && row.metadata.kind == expectedKind &&
                    row.metadata.table == expectedTable && row.row.table == expectedTable &&
                    row.row.rowId == expectedRowId && row.row.digest().value == expectedDigest &&
                    row.row.number("revision") == expectedRevision.value)
                val key = row.row.key()
                try { historyShapeV2(key.contentEquals(version.key)) } finally { key.fill(0) }
                expectedProtectedBinding(row.row, coordinates, scope, scopeKey)
            } finally { item.clear() }
        }
        val (expectedBinding, loginKey) = bindingAndLogin
        val plaintextItem = requireNext(dao)
        try {
            val plaintext = plaintextItem as? RuntimeHistoryReadItem.Plaintext ?: malformed()
            historyShapeV2(plaintext.metadata.pass == pass && plaintext.metadata.table == expectedTable &&
                plaintext.metadata.rowId == expectedRowId && plaintext.metadata.protectedBinding == expectedBinding)
            val decoded = decodeProtected(expectedTable, expectedBinding, loginKey, plaintext.bytes, coordinates, scope)
            verifyPlaintext(expectedBinding, plaintext.bytes, decoded)
        } finally { plaintextItem.clear() }
        if (version.afterKind == RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag) {
            consumeGroupEnd(dao, pass, expectedTable)
        }
    }

    private suspend fun consumeChunksAndVerifyCommitment(
        dao: RuntimeHistoryDao,
        chunkPass: NativeHistoryReadPassV2,
        stream: RuntimeHistoryEventStreamV2,
        capsule: RuntimeHistoryCapsule,
        expectedDigest: PayloadDigest,
        expectedEncodedBytes: Long,
        verifyCapsule: (NativeHistoryOriginalIntentV2) -> Unit,
    ) {
        while (true) {
            val item = requireNext(dao)
            try {
                if (item is RuntimeHistoryReadItem.Boundary) {
                    requireGroupEnd(item, chunkPass, RuntimeHistoryTableV2.CHUNK)
                    break
                }
                val row = item as? RuntimeHistoryReadItem.Row ?: malformed()
                historyShapeV2(row.metadata.pass == chunkPass &&
                    row.metadata.kind == NativeHistoryRowKindV2.PHYSICAL &&
                    row.metadata.table == RuntimeHistoryTableV2.CHUNK)
                val chunk = row.row.chunk()
                try {
                    stream.appendChunk(chunk)
                    capsule.append(chunk)
                } finally { chunk.bytes.fill(0) }
            } finally { item.clear() }
        }
        val commitment = stream.finish()
        historyShapeV2(commitment.digest == expectedDigest && commitment.encodedBytes == expectedEncodedBytes)
        verifyCapsule(capsule.finish())
    }

    private suspend fun <T> consumePhysicalRow(
        dao: RuntimeHistoryDao,
        pass: NativeHistoryReadPassV2,
        table: RuntimeHistoryTableV2,
        decode: (RuntimeHistoryRowViewV2) -> T,
    ): T {
        val item = requireNext(dao)
        return try {
            val row = item as? RuntimeHistoryReadItem.Row ?: malformed()
            historyShapeV2(row.metadata.pass == pass && row.metadata.kind == NativeHistoryRowKindV2.PHYSICAL &&
                row.metadata.table == table)
            decode(row.row)
        } finally { item.clear() }
    }

    private suspend fun consumeGroupEnd(dao: RuntimeHistoryDao, pass: NativeHistoryReadPassV2, table: RuntimeHistoryTableV2) {
        val item = requireNext(dao)
        try {
            val boundary = item as? RuntimeHistoryReadItem.Boundary ?: malformed()
            requireGroupEnd(boundary, pass, table)
        } finally { item.clear() }
    }

    private suspend fun consumePassEnd(dao: RuntimeHistoryDao, pass: NativeHistoryReadPassV2, table: RuntimeHistoryTableV2) {
        val item = requireNext(dao)
        try {
            val boundary = item as? RuntimeHistoryReadItem.Boundary ?: malformed()
            historyShapeV2(boundary.metadata.kind == NativeHistoryRowKindV2.PASS_END &&
                boundary.metadata.pass == pass && boundary.metadata.table == table)
        } finally { item.clear() }
    }

    private fun requireGroupEnd(boundary: RuntimeHistoryReadItem.Boundary, pass: NativeHistoryReadPassV2, table: RuntimeHistoryTableV2) {
        historyShapeV2(boundary.metadata.kind == NativeHistoryRowKindV2.GROUP_END &&
            boundary.metadata.pass == pass && boundary.metadata.table == table)
    }

    private suspend fun requireNext(dao: RuntimeHistoryDao): RuntimeHistoryReadItem {
        currentCoroutineContext().ensureActive()
        return dao.next() ?: malformed()
    }

    private fun expectedProtectedBinding(
        row: RuntimeHistoryRowViewV2,
        coordinates: SelfOwnedAllocationCoordinatesV1,
        scope: BranchScope,
        scopeKey: String,
    ): Pair<ProtectedLocalBinding, String?> {
        historyShapeV2(row.text("scope") == scopeKey && row.text("keyId") == coordinates.storageKeyId.value)
        fun id(name: String): DomainId = DomainId(row.text(name))
        val key = when (row.table) {
            RuntimeHistoryTableV2.ACCOUNT -> ProtectedLocalRecordKey.Account(scope, id("actorId"))
            RuntimeHistoryTableV2.POLICY -> ProtectedLocalRecordKey.EffectivePolicy(scope, id("actorId"))
            RuntimeHistoryTableV2.ADMISSION -> ProtectedLocalRecordKey.Admission(scope, id("deviceId"))
            RuntimeHistoryTableV2.THROTTLE -> {
                val dimension = row.text("dimensionKey")
                val selector = if (dimension == "account") ThrottleDimension.Account else {
                    historyShapeV2(dimension.startsWith("device:") && dimension.length == 43)
                    ThrottleDimension.Device(DomainId(dimension.substring(7)))
                }
                ProtectedLocalRecordKey.Throttle(ThrottleKey(scope, id("actorId"), selector))
            }
            RuntimeHistoryTableV2.CONFIGURATION -> ProtectedLocalRecordKey.AuthConfiguration(scope, id("actorId"))
            RuntimeHistoryTableV2.AUTH_EVENT -> ProtectedLocalRecordKey.AuthEvent(scope, id("eventId"))
            else -> malformed()
        }
        return ProtectedLocalBinding(key, Revision(row.number("revision"))) to
            if (row.table == RuntimeHistoryTableV2.CONFIGURATION) row.text("loginKey") else null
    }

    private fun decodeProtected(
        table: RuntimeHistoryTableV2,
        binding: ProtectedLocalBinding,
        loginKey: String?,
        bytes: ByteArray,
        coordinates: SelfOwnedAllocationCoordinatesV1,
        scope: BranchScope,
    ): Any = when (table) {
        RuntimeHistoryTableV2.ACCOUNT -> ProtectedLocalSecurityCodec.decodeAccount(binding, bytes).also { account ->
            historyShapeV2(account.state.scope == scope)
            account.credential?.let { historyShapeV2(it.pepperReference.keyId == coordinates.pepperKeyId) }
        }
        RuntimeHistoryTableV2.POLICY -> LocalEffectivePolicyCodec.decodePolicy(binding, bytes)
        RuntimeHistoryTableV2.ADMISSION -> ProtectedLocalSecurityCodec.decodeAdmission(binding, bytes)
        RuntimeHistoryTableV2.THROTTLE -> ProtectedLocalSecurityCodec.decodeThrottle(binding, bytes)
        RuntimeHistoryTableV2.CONFIGURATION -> LocalAuthenticationCodec.decodeConfiguration(binding, bytes).also {
            historyShapeV2(it.loginKey == loginKey)
        }
        RuntimeHistoryTableV2.AUTH_EVENT -> {
            historyShapeV2(binding.key != ProtectedLocalRecordKey.AuthEvent(scope, coordinates.installationId))
            LocalAuthenticationCodec.decodeEvent(binding, bytes).also {
                historyShapeV2(it.kind != LocalAuthEventKind.BRANCH_INSTALLED)
            }
        }
        else -> malformed()
    }

    private fun requireEmployeeMutation(
        scope: BranchScope,
        row: RuntimeHistoryRowVersionRowV2,
        expected: LocalEmployeeEnrollmentProtectedImage,
        ordinal: Int,
    ) {
        val key = expected.runtimeKey(scope)
        val table = RuntimeHistoryTableV2.entries.single { it.protectedTable == expected.table }
        try {
            historyShapeV2(row.ordinal == ordinal && row.tableTag == table.tag && row.key.contentEquals(key) &&
                row.version == 1L && row.previousSequence == null && row.previousOrdinal == null &&
                row.previousVersion == null && row.beforeRowId == null && row.beforeDigest == null &&
                row.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag && row.afterRowId != null &&
                row.afterDigest != null &&
                row.afterKind == (if (table.immutable) RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag else RuntimeHistoryAfterKindV2.IMAGE.tag))
        } finally { key.fill(0) }
    }

    private fun requirePolicyMutation(
        scope: BranchScope,
        row: RuntimeHistoryRowVersionRowV2,
        expected: LocalEmployeePolicyActivationProtectedImage,
        ordinal: Int,
    ) {
        val key = expected.runtimePolicyKey(scope)
        val table = RuntimeHistoryTableV2.entries.single { it.protectedTable == expected.table }
        val insert = table.immutable
        try {
            historyShapeV2(row.ordinal == ordinal && row.tableTag == table.tag && row.key.contentEquals(key) &&
                row.version == expected.revision.value + 1L && row.afterRowId != null && row.afterDigest != null &&
                row.mutationKind == (if (insert) RuntimeHistoryMutationKindV2.INSERT.tag else RuntimeHistoryMutationKindV2.UPDATE.tag) &&
                row.afterKind == (if (insert) RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag else RuntimeHistoryAfterKindV2.IMAGE.tag))
            if (insert) historyShapeV2(row.previousSequence == null && row.previousOrdinal == null &&
                row.previousVersion == null && row.beforeRowId == null && row.beforeDigest == null &&
                row.imageOffset == null && row.imageBytes == null)
            else historyShapeV2(row.previousSequence != null && checkNotNull(row.previousSequence) < row.sequence &&
                row.previousOrdinal != null && row.previousVersion == expected.revision.value &&
                row.beforeRowId != null && row.beforeRowId == row.afterRowId && row.beforeDigest != null &&
                row.imageOffset != null && row.imageBytes != null)
        } finally { key.fill(0) }
    }

    private fun requireDeviceAdmissionLiteralEffects(
        coordinates: SelfOwnedAllocationCoordinatesV1,
        scope: BranchScope,
        source: NativeDeviceAdmissionHistorySource,
    ) {
        val requested = source.requested
        val admissions = requested.retainedAdmissions.map { it.deviceId to digest(ProtectedLocalSecurityCodec.encodeAdmission(it)) }
        historyShapeV2(admissions == source.evidence.admissionDigests &&
            requested.retainedAdmissions.single { it.deviceId == coordinates.deviceId }.admitted)
        for (image in source.evidence.images) {
            val bytes = when (image.table) {
                ProtectedLocalTable.ADMISSION -> requested.copyCanonicalServiceAdmission()
                ProtectedLocalTable.THROTTLE -> ProtectedLocalSecurityCodec.encodeThrottle(freshAdmissionThrottle(scope, source, image.recordId))
                ProtectedLocalTable.AUTH_EVENT -> LocalAuthenticationCodec.encodeEvent(admissionAuthEvent(scope, source))
                else -> malformed()
            }
            historyShapeV2(digest(bytes) == image.plaintextDigest)
        }
    }

    private fun requireDeviceAdmissionMutation(
        scope: BranchScope,
        row: RuntimeHistoryRowVersionRowV2,
        image: NativeDeviceAdmissionEffectImage,
        ordinal: Int,
    ) {
        val table = RuntimeHistoryTableV2.entries.single { it.protectedTable == image.table }
        val key = image.runtimeDeviceAdmissionKey(scope)
        try {
            historyShapeV2(row.ordinal == ordinal && row.tableTag == table.tag && row.key.contentEquals(key) &&
                image.revision.value < Long.MAX_VALUE && row.version == image.revision.value + 1L &&
                row.afterRowId != null && row.afterDigest != null &&
                row.afterKind == (if (table.immutable) RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag else RuntimeHistoryAfterKindV2.IMAGE.tag) &&
                (if (table.immutable) row.imageOffset == null && row.imageBytes == null else row.imageOffset != null && row.imageBytes != null))
            if (image.mutation == LocalDeviceReadmissionMutationV1.INSERT) {
                historyShapeV2(row.version == 1L && row.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag &&
                    row.previousSequence == null && row.previousOrdinal == null && row.previousVersion == null &&
                    row.beforeRowId == null && row.beforeDigest == null)
            } else {
                historyShapeV2(ordinal == 0 && table == RuntimeHistoryTableV2.ADMISSION &&
                    row.mutationKind == RuntimeHistoryMutationKindV2.UPDATE.tag &&
                    row.previousSequence != null && checkNotNull(row.previousSequence) < row.sequence &&
                    row.previousOrdinal != null && row.previousVersion == image.revision.value &&
                    row.beforeRowId != null && row.beforeDigest != null && row.afterRowId == row.beforeRowId)
            }
        } finally { key.fill(0) }
    }

    private fun freshAdmissionThrottle(
        scope: BranchScope,
        source: NativeDeviceAdmissionHistorySource,
        actor: DomainId,
    ): PersistentThrottleState = PersistentThrottleState(
        ThrottleKey(scope, actor, ThrottleDimension.Device(source.requested.request.targetId)),
        Revision(0), 0, source.evidence.eventAt, 0, null,
    )

    private fun admissionAuthEvent(
        scope: BranchScope,
        source: NativeDeviceAdmissionHistorySource,
    ): LocalAuthEvent = LocalAuthEvent(
        scope, source.requested.request.requestId, LocalAuthEventKind.DEVICE_ADMITTED,
        source.requested.request.targetId, null, null, null, source.evidence.eventAt,
        source.requested.request.contentDigest,
    )

    private fun LocalEmployeeEnrollmentProtectedImage.matchesHistoryBinding(
        binding: ProtectedLocalBinding,
        scope: BranchScope,
    ): Boolean = binding.key.scope == scope && binding.key.table == table &&
        binding.key.recordId == recordId && binding.revision == Revision(0) &&
        ((binding.key as? ProtectedLocalRecordKey.Throttle)?.dimensionKey ?: "") == dimension

    private fun NativeDeviceAdmissionEffectImage.matchesHistoryBinding(
        binding: ProtectedLocalBinding,
        scope: BranchScope,
    ): Boolean = binding.key.scope == scope && binding.key.table == table &&
        binding.key.recordId == recordId && binding.revision == revision &&
        ((binding.key as? ProtectedLocalRecordKey.Throttle)?.dimensionKey ?: "") == dimension

    private fun requireSameVersion(left: RuntimeHistoryRowVersionRowV2, right: RuntimeHistoryRowVersionRowV2) {
        val a = RuntimeHistoryCodecV2.encodeMutation(left)
        val b = RuntimeHistoryCodecV2.encodeMutation(right)
        try { historyShapeV2(a.contentEquals(b)) } finally { a.fill(0); b.fill(0) }
    }

    private fun recordedHead(header: RuntimeHistoryEventHeaderV2, digest: PayloadDigest): NativeHistoryRecordedHeadV2 =
        NativeHistoryRecordedHeadV2(header.sequence, digest, header.installationGenesisDigest,
            header.commandEpoch, header.commandSequence, header.commandDigest,
            header.roleCommitment, header.recoveryCommitment)

    private fun digest(bytes: ByteArray): PayloadDigest = try { sha256(bytes) } finally { bytes.fill(0) }
    private fun malformed(): Nothing = throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
}
