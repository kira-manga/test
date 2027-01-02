package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId

/**
 * Business publications, catalog batch publication, serial registration, private serial
 * publication, serial custody control, and shared native business-operation dispatch for
 * [AndroidSelfOwnedInstallationLifetime].
 */
internal class SelfOwnedBusinessAndSerialPublicationsDelegate :
    SelfOwnedCompanyBusinessPublicationsOwner,
    SelfOwnedOriginalSerialCustodyOwnerV1,
    SelfOwnedSerialPrivatePublicationController,
    LocalCompanyBusinessPublicationController,
    LocalCompanySerialRegistrationController,
    LocalCompanyCatalogBatchController {
    private lateinit var owner: AndroidSelfOwnedInstallationLifetime

    internal fun attach(lifetime: AndroidSelfOwnedInstallationLifetime) {
        check(!::owner.isInitialized)
        owner = lifetime
    }

    internal var businessPublicationsNative: LocalCompanyBusinessPublicationCore? = null
    private var businessPublications: LocalCompanyBusinessPublications? = null
    private var serialCustodyControl: OriginalLocalSerialCustodyControlV1? = null
    private class CachedBusinessPublicationSnapshot(
        val stamp: Any,
        val snapshot: NativeCompanyBusinessPublicationSnapshot,
    )
    @Volatile private var cachedRoomPublicationSnapshot: CachedBusinessPublicationSnapshot? = null

    internal fun clearVerifiedObservations() {
        cachedRoomPublicationSnapshot = null
    }

    internal fun sameBusinessPublicationsNative(): LocalCompanyBusinessPublicationCore {
        businessPublicationsNative?.let { return it }
        val native = JcaBusinessPublicationCustody(
            requireNotNull(owner.environment),
            owner.work,
            owner.companyIssuance,
            owner.companyAuthority.sameWorkflowCustodyNative(),
        )
        val history = owner.sameHistoryAnchorNative()
        return LocalCompanyBusinessPublicationCore(native, history::snapshotOriginal).also { businessPublicationsNative = it }
    }

    internal fun captureOriginalBusinessPublicationObservationNative(
        frame: SelfOwnedNativeRoomFrame,
    ): NativeCompanyBusinessPublicationObservation? {
        val snapshot = captureOriginalBusinessPublicationSnapshotNative(frame.original) ?: return null
        return NativeCompanyBusinessPublicationObservation(frame, snapshot)
    }

    /**
     * Captures the completed business-publication snapshot for a write Room frame, keyed by the
     * live P1 `BUSINESS_PUBLICATIONS` (+ registry/bootstrap) file stat stamp so ordinary writes
     * (orders, stock, cash, payments, routes) do not trigger a full P1 registry continuity scan
     * and decryption when nothing in P1 changed — while any actual change immediately busts the
     * cache and forces a full authenticated read.
     */
    internal fun captureOriginalBusinessPublicationSnapshotNative(
        original: OriginalNativeHistorySnapshot,
    ): NativeCompanyBusinessPublicationSnapshot? {
        try { NativeBusinessPublicationObservationWire.requireBeforeRoomSubmission(original) }
        catch (_: IllegalArgumentException) { return null }
        val authority = owner.companyAuthority
        if (authority.isAdditionalBranchInstallation()) {
            authority.requireAdditionalBranchOriginVerified()
            return null
        }
        val cached = cachedRoomPublicationSnapshot
        if (cached != null) {
            val stamp = authority.businessPublicationsFileStampIfOpen()
            if (stamp != null && stamp == cached.stamp) {
                return cached.snapshot
            }
        }
        val registry = authority.sameOriginalIssuerRegistryNeutral()
        if (!authority.holdsCompanyContainer(registry)) {
            authority.requireOriginalOnlyIssuerNative(registry)
            return null
        }
        val stampBefore = registry.businessPublicationsFileStamp()
        val snapshot = sameBusinessPublicationsNative().captureRoomSnapshot(original)
        val stampAfter = registry.businessPublicationsFileStamp()
        if (snapshot != null && stampBefore != null && stampBefore == stampAfter && !owner.dataUseDeniedNoIo()) {
            cachedRoomPublicationSnapshot = CachedBusinessPublicationSnapshot(stampAfter, snapshot)
        } else {
            cachedRoomPublicationSnapshot = null
        }
        return snapshot
    }

    override suspend fun prepareSerialPrivateRoomChild(
        frame: SelfOwnedNativeRoomFrame,
        child: NativeHistoryRecordedHeadV2,
        access: NativeSerialPrivateRequestCapsuleV1,
        origin: NativeSerialPrivateRequestCapsuleV1,
        declaration: NativeHistoryProtectedFinalDeclaration,
    ) {
        owner.roomAndRecovery.requireNotRetailCashierPreview()
        when (val result = owner.work.run {
            val accessInputs = access.copyNativeInputs()
            val originInputs = try {
                origin.copyNativeInputs()
            } catch (failure: Throwable) {
                accessInputs.clear()
                throw failure
            }
            object : AndroidOwnedTask<Unit> {
                override fun execute() {
                    requireNotNull(owner.environment).requireExistingOriginalObservation()
                    owner.requireDataNative()
                    val room = owner.roomAndRecovery
                    serialPrivateRequire(
                        owner.historyClaimed.get() && owner.originalPeer?.isCurrent() == true && room.roomFrame === frame &&
                            frame.ownerIdentity === owner.ownerToken && frame.approvedOperationId == null && !frame.readOnly,
                    )
                    requireNotNull(room.roomDriver).requireAttached(frame)
                    val actual = requireNotNull(owner.historyAnchor).requireSameOriginalCut(frame.original)
                    val record = actual.record
                    serialPrivateRequire(
                        record.parent != null && record.pending == null && record.nativeDatabase != null &&
                            record.issuerAcknowledgement != null,
                    )
                    val requests = decodeSerialPrivateRequests(accessInputs, originInputs)
                    try {
                        requireSerialPrivateRequestPair(record, requests, accessInputs, originInputs)
                        serialPrivateRequire(
                            record.protectedFinalDecisions.none {
                                it.declaration.originalRequestId == requests.access.requestId
                            },
                        )
                        val intent = accessInputs.intent(requests.access, declaration.actorId)
                        declaration.requireIntent(intent)
                        if (requests.access.operation == NativeSerialPrivatePublicationOperationV1.ORIGIN_PREPARE) {
                            // The requester origin must predate its native record; matching old
                            // native bytes without an origin can never be adopted by a new actor.
                            val proposal = requests.origin.originalProposal()
                            try {
                                val native = sameBusinessPublicationsNative()
                                native.withVerifiedIssuerHistory(actual) { native.requireFreshPrivateSerialOrigin(proposal) }
                            } finally {
                                proposal.discardUndeliveredNativeContent()
                            }
                        } else {
                            val originalDecision = requireSerialPrivateDecision(record, requests.origin, originInputs)
                            serialPrivateRequire(originalDecision.declaration.actorId == declaration.actorId)
                        }
                        requireSerialPrivateAccessNow(declaration, null)
                        try {
                            NativeHistoryFinalDecisionCapacity.requireBeforeRoomSubmission(actual)
                        } catch (_: IllegalArgumentException) {
                            selfOwnedFail(SelfOwnedInstallationFailureV1.CAPACITY_EXHAUSTED)
                        }
                        requireNotNull(owner.historyAnchor).retainRoomChild(frame, child, intent, null, null, declaration, null, null)
                        owner.requireDataNative()
                    } catch (_: IllegalArgumentException) {
                        selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
                    } catch (_: LocalCompanyAuthorityRefusal) {
                        selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
                    } finally {
                        requests.clear()
                    }
                }
                override fun discard(value: Unit) = Unit
                override fun clearInputs() {
                    accessInputs.clear()
                    originInputs.clear()
                }
            }
        }) {
            is AndroidOwnedResult.Value -> Unit
            is AndroidOwnedResult.Unavailable -> throw NativeHistoryUnavailable(result.reason)
        }
    }

    private class SerialPrivateRequests(
        val access: NativeSerialPrivatePublicationRequestV1,
        val origin: NativeSerialPrivatePublicationRequestV1,
    ) {
        fun clear() {
            access.clearOriginalContent()
            origin.clearOriginalContent()
        }
    }

    private fun decodeSerialPrivateRequests(
        access: NativeSerialPrivateRequestInputsV1,
        origin: NativeSerialPrivateRequestInputsV1,
    ): SerialPrivateRequests {
        var accessRequest: NativeSerialPrivatePublicationRequestV1? = null
        return try {
            val decodedAccess = NativeSerialPrivatePublicationRequestCodecV1.decode(access.requestBytes)
            accessRequest = decodedAccess
            SerialPrivateRequests(decodedAccess, NativeSerialPrivatePublicationRequestCodecV1.decode(origin.requestBytes))
        } catch (_: IllegalArgumentException) {
            accessRequest?.clearOriginalContent()
            selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
        } catch (failure: Throwable) {
            accessRequest?.clearOriginalContent()
            throw failure
        }
    }

    private fun serialPrivateRequire(condition: Boolean) {
        if (!condition) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
    }

    private fun requireSerialPrivateRequestPair(
        record: NativeHistoryAnchorRecordV2,
        requests: SerialPrivateRequests,
        access: NativeSerialPrivateRequestInputsV1,
        origin: NativeSerialPrivateRequestInputsV1,
    ) {
        serialPrivateRequire(
            requests.origin.operation == NativeSerialPrivatePublicationOperationV1.ORIGIN_PREPARE &&
                requests.access.sameTarget(requests.origin) && requests.origin.scope == record.allocation.coordinates.scope &&
                requests.origin.originalAllocationDigest == record.allocation.digest,
        )
        if (requests.access.operation == NativeSerialPrivatePublicationOperationV1.ORIGIN_PREPARE) {
            serialPrivateRequire(
                access.requestBytes.contentEquals(origin.requestBytes) &&
                    access.dependencyBytes.contentEquals(origin.dependencyBytes) &&
                    access.factBytes.contentEquals(origin.factBytes),
            )
        } else {
            serialPrivateRequire(
                requests.access.originRequestId == requests.origin.requestId &&
                    requests.access.originRequestDigest == sha256(origin.requestBytes),
            )
        }
    }

    /** Select only from the reauthenticated actual anchor, never a caller decision DTO. */
    private fun requireSerialPrivateDecision(
        record: NativeHistoryAnchorRecordV2,
        request: NativeSerialPrivatePublicationRequestV1,
        inputs: NativeSerialPrivateRequestInputsV1,
    ): NativeHistoryProtectedFinalDecision {
        val decision = record.protectedFinalDecisions.singleOrNull { it.declaration.originalRequestId == request.requestId }
            ?: selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
        serialPrivateRequire(
            decision.scope == record.allocation.coordinates.scope &&
                decision.originalAllocationDigest == record.allocation.digest &&
                decision.declaration.originalRequestDigest == sha256(inputs.requestBytes),
        )
        val intent = inputs.intent(request, decision.declaration.actorId)
        decision.declaration.requireIntent(intent)
        val intentBytes = SelfOwnedNativeHistoryWireV2.encodeIntent(intent)
        try {
            serialPrivateRequire(sha256(intentBytes) == decision.originalIntentDigest)
        } finally {
            intentBytes.fill(0)
        }
        return decision
    }

    /** Native issuer/boot/elapsed observation; historical origin expiry is deliberately not renewed. */
    private fun requireSerialPrivateAccessNow(
        declaration: NativeHistoryProtectedFinalDeclaration,
        finalObservation: LocalAuthenticationObservation?,
    ) {
        val sample = owner.historyClockSampleNative()
        try {
            declaration.requireObservation(LocalAuthenticationObservation(sample.issuerContextId, sample.moment))
        } catch (_: IllegalArgumentException) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED)
        }
        finalObservation?.let {
            serialPrivateRequire(
                sample.issuerContextId == it.issuerContextId && sample.moment.bootId == it.moment.bootId &&
                    sample.moment.elapsedMillis >= it.moment.elapsedMillis,
            )
        }
    }

    override suspend fun readOriginalBusinessPublications(): LocalCompanyAuthorityResult<LocalCompanyBusinessPublications> =
        businessOperation(operational = false) {
            val trust = sameBusinessPublicationsNative().readTrust()
            businessPublications ?: LocalCompanyBusinessPublications(owner, trust).also { businessPublications = it }
        }

    override suspend fun prepare(proposal: CompanyBusinessPublicationProposal): LocalCompanyAuthorityResult<CompanyBusinessPublicationAction> =
        businessOperation(operational = true, newIssuance = true) {
            if (proposal.kind.isOriginalSerialKindV1()) selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
            sameBusinessPublicationsNative().prepare(proposal)
        }

    override suspend fun approve(
        action: CompanyBusinessPublicationAction,
        headLogin: String,
        headSecret: CharArray,
    ): LocalCompanyAuthorityResult<CompanyBusinessPublicationOutput> {
        try {
            return businessOperation(
                operational = true,
                newIssuance = true,
                secret = headSecret,
                tracePublicationDelivery = true,
            ) { owned ->
                sameBusinessPublicationsNative().approve(action, headLogin, requireNotNull(owned))
            }
        } finally {
            headSecret.fill('\u0000')
        }
    }

    override suspend fun recover(originalActionId: DomainId): LocalCompanyAuthorityResult<CompanyBusinessPublicationOutput> =
        businessOperation(operational = true) {
            val native = sameBusinessPublicationsNative()
            native.requireNonSerialFacadeAction(originalActionId)
            native.recover(originalActionId)
        }

    override suspend fun review(originalActionId: DomainId): LocalCompanyAuthorityResult<CompanyBusinessPublicationAction> =
        businessOperation(operational = true) {
            val native = sameBusinessPublicationsNative()
            native.requireNonSerialFacadeAction(originalActionId)
            native.review(originalActionId)
        }

    override suspend fun retained(): LocalCompanyAuthorityResult<List<CompanyBusinessPublicationReference>> =
        businessOperation(operational = true) {
            sameBusinessPublicationsNative().retained().filterNot { it.kind.isOriginalSerialKindV1() }
        }

    override suspend fun publishCatalogBatch(
        proposal: CompanyCatalogBatchProposal,
        headLogin: String,
        headSecret: CharArray,
    ): LocalCompanyAuthorityResult<CompanyCatalogBatchOutput> {
        try {
            return businessOperation(
                operational = true,
                newIssuance = true,
                secret = headSecret,
                tracePublicationDelivery = true,
            ) { owned ->
                sameBusinessPublicationsNative().publishCatalogBatch(proposal, headLogin, requireNotNull(owned))
            }
        } finally {
            headSecret.fill('\u0000')
        }
    }

    override suspend fun originalSerialRegistrationAllocation(): LocalCompanyAuthorityResult<NativeLocalSerialRegistrationAllocation> =
        businessOperation(operational = true) { sameBusinessPublicationsNative().originalSerialRegistrationAllocation() }

    override suspend fun prepareOriginalSerialAuthority(): LocalCompanyAuthorityResult<CompanyBusinessPublicationAction> =
        LocalCompanyAuthorityResult.Unavailable(
            LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
            SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
        )

    override suspend fun planOriginalSerialAuthority(): LocalCompanyAuthorityResult<CompanyBusinessPublicationProposal> =
        businessOperation(operational = true, newIssuance = true) {
            val record = requireNotNull(owner.historyAnchor).snapshotOriginal().record
            val originId = NativeSerialPrivatePublicationRequestCodecV1.originRequestId(
                record.allocation.coordinates.scope,
                record.allocation.digest,
                CompanyBusinessPublicationKind.SERIAL_AUTHORITY_V1,
                null,
            )
            if (record.protectedFinalDecisions.any { it.declaration.originalRequestId == originId }) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
            }
            sameBusinessPublicationsNative().planOriginalSerialAuthority()
        }

    override suspend fun prepareOriginalPrivateSerialPublication(
        settled: OriginalNativeHistorySnapshot,
        access: NativeSerialPrivateRequestCapsuleV1,
        origin: NativeSerialPrivateRequestCapsuleV1,
    ): LocalCompanyAuthorityResult<CompanyBusinessPublicationAction> = serialPrivateOperation(
        settled = settled,
        access = access,
        origin = origin,
        operations = setOf(NativeSerialPrivatePublicationOperationV1.ORIGIN_PREPARE, NativeSerialPrivatePublicationOperationV1.PREPARE),
        newIssuance = true,
        validateOutput = { native, proposal, request, result ->
            requireSerialPrivateReturnedAction(native, proposal, request, result.originalActionId)
        },
        discardOutput = { it.proposal.discardUndeliveredNativeContent() },
    ) { native, proposal, _ ->
        native.preparePrivateSerialPublication(proposal)
    }

    override suspend fun reviewOriginalPrivateSerialPublication(
        settled: OriginalNativeHistorySnapshot,
        access: NativeSerialPrivateRequestCapsuleV1,
        origin: NativeSerialPrivateRequestCapsuleV1,
    ): LocalCompanyAuthorityResult<CompanyBusinessPublicationAction> = serialPrivateOperation(
        settled = settled,
        access = access,
        origin = origin,
        operations = setOf(NativeSerialPrivatePublicationOperationV1.REVIEW),
        newIssuance = true,
        validateOutput = { native, proposal, request, result ->
            requireSerialPrivateReturnedAction(native, proposal, request, result.originalActionId)
        },
        discardOutput = { it.proposal.discardUndeliveredNativeContent() },
    ) { native, proposal, request ->
        native.reviewPrivateSerialPublication(requireNotNull(request.originalActionId), proposal)
    }

    override suspend fun recoverOriginalPrivateSerialPublication(
        settled: OriginalNativeHistorySnapshot,
        access: NativeSerialPrivateRequestCapsuleV1,
        origin: NativeSerialPrivateRequestCapsuleV1,
    ): LocalCompanyAuthorityResult<CompanyBusinessPublicationOutput> = serialPrivateOperation(
        settled = settled,
        access = access,
        origin = origin,
        operations = setOf(NativeSerialPrivatePublicationOperationV1.RECOVER),
        newIssuance = false,
        validateOutput = { native, proposal, request, result ->
            requireSerialPrivateReturnedAction(native, proposal, request, result.originalActionId)
        },
        discardOutput = { it.proposal.discardUndeliveredNativeContent() },
    ) { native, proposal, request ->
        native.recoverPrivateSerialPublication(requireNotNull(request.originalActionId), proposal)
    }

    override suspend fun statusOriginalPrivateSerialPublication(
        settled: OriginalNativeHistorySnapshot,
        access: NativeSerialPrivateRequestCapsuleV1,
        origin: NativeSerialPrivateRequestCapsuleV1,
    ): LocalCompanyAuthorityResult<CompanyBusinessPublicationReference?> = serialPrivateOperation(
        settled = settled,
        access = access,
        origin = origin,
        operations = setOf(NativeSerialPrivatePublicationOperationV1.STATUS),
        newIssuance = false,
        validateOutput = { native, proposal, _, result ->
            serialPrivateRequire(native.statusPrivateSerialPublication(proposal) == result)
        },
        discardOutput = {},
    ) { native, proposal, _ -> native.statusPrivateSerialPublication(proposal) }

    private fun requireSerialPrivateReturnedAction(
        native: LocalCompanyBusinessPublicationCore,
        proposal: CompanyBusinessPublicationProposal,
        request: NativeSerialPrivatePublicationRequestV1,
        actionId: DomainId,
    ) {
        native.requirePrivateSerialPublication(actionId, proposal)
        request.originalActionId?.let { serialPrivateRequire(actionId == it) }
    }

    /**
     * Closed source-authored native tasks under the same original custody. Capsule bytes
     * are authenticated only by reconstructing the intents of actual retained decisions.
     * Current access must be the exact settled tip; origin is immutable historical evidence.
     */
    private suspend fun <T> serialPrivateOperation(
        settled: OriginalNativeHistorySnapshot,
        access: NativeSerialPrivateRequestCapsuleV1,
        origin: NativeSerialPrivateRequestCapsuleV1,
        operations: Set<NativeSerialPrivatePublicationOperationV1>,
        newIssuance: Boolean,
        validateOutput: (LocalCompanyBusinessPublicationCore, CompanyBusinessPublicationProposal, NativeSerialPrivatePublicationRequestV1, T) -> Unit,
        discardOutput: (T) -> Unit,
        body: (LocalCompanyBusinessPublicationCore, CompanyBusinessPublicationProposal, NativeSerialPrivatePublicationRequestV1) -> T,
    ): LocalCompanyAuthorityResult<T> {
        if (synchronized(owner.contextGate) {
                owner.contextPhase != AndroidSelfOwnedInstallationLifetime.ContextPhase.TRANSFERRED || owner.dataUseDeniedNoIo()
            }
        ) {
            return LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE,
                SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE,
            )
        }
        val outcome = owner.work.run {
            val accessInputs = access.copyNativeInputs()
            val originInputs = try {
                origin.copyNativeInputs()
            } catch (failure: Throwable) {
                accessInputs.clear()
                throw failure
            }
            object : AndroidOwnedTask<LocalCompanyAuthorityResult<T>> {
                override fun execute(): LocalCompanyAuthorityResult<T> {
                    requireNotNull(owner.environment).requireExistingOriginalObservation()
                    owner.requireDataNative()
                    val room = owner.roomAndRecovery
                    serialPrivateRequire(
                        owner.historyClaimed.get() && owner.originalPeer?.isCurrent() == true &&
                            room.roomDriver != null && room.roomFrame == null,
                    )
                    val actual = requireNotNull(owner.historyAnchor).requireSameOriginalCut(settled)
                    val record = actual.record
                    serialPrivateRequire(
                        record.nativeDatabase != null && record.parent != null && record.pending == null &&
                            record.issuerAcknowledgement != null,
                    )
                    val requests = decodeSerialPrivateRequests(accessInputs, originInputs)
                    var proposal: CompanyBusinessPublicationProposal? = null
                    try {
                        serialPrivateRequire(requests.access.operation in operations)
                        requireSerialPrivateRequestPair(record, requests, accessInputs, originInputs)
                        val accessDecision = requireSerialPrivateDecision(record, requests.access, accessInputs)
                        val originalDecision = requireSerialPrivateDecision(record, requests.origin, originInputs)
                        serialPrivateRequire(
                            accessDecision.child == record.parent &&
                                accessDecision.declaration.actorId == originalDecision.declaration.actorId,
                        )
                        requireSerialPrivateAccessNow(accessDecision.declaration, accessDecision.observed)
                        if (newIssuance && !owner.newCeremoniesAllowedNoIo()) {
                            selfOwnedFail(SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN)
                        }
                        val native = sameBusinessPublicationsNative()
                        val originalProposal = requests.origin.originalProposal()
                        proposal = originalProposal
                        val result = try {
                            native.withVerifiedIssuerHistory(actual) { body(native, originalProposal, requests.access) }
                        } catch (refusal: LocalCompanyAuthorityRefusal) {
                            return LocalCompanyAuthorityResult.Unavailable(refusal.reason)
                        }
                        try {
                            // A revoked/expired delivery never exports the retained review or
                            // result. The native record remains available to a later valid access.
                            owner.requireDataNative()
                            val afterCut = requireNotNull(owner.historyAnchor).requireSameOriginalCut(actual)
                            val after = afterCut.record
                            val finalAccess = requireSerialPrivateDecision(after, requests.access, accessInputs)
                            val finalOriginal = requireSerialPrivateDecision(after, requests.origin, originInputs)
                            serialPrivateRequire(
                                after.pending == null && finalAccess.child == after.parent &&
                                    finalAccess == accessDecision && finalOriginal == originalDecision &&
                                    finalAccess.declaration.actorId == finalOriginal.declaration.actorId,
                            )
                            native.withVerifiedIssuerHistory(afterCut) {
                                validateOutput(native, originalProposal, requests.access, result)
                            }
                            owner.requireDataNative()
                            requireSerialPrivateAccessNow(finalAccess.declaration, finalAccess.observed)
                            return LocalCompanyAuthorityResult.Value(result)
                        } catch (failure: Throwable) {
                            discardOutput(result)
                            throw failure
                        }
                    } catch (_: IllegalArgumentException) {
                        selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
                    } finally {
                        proposal?.discardUndeliveredNativeContent()
                        requests.clear()
                    }
                }
                override fun discard(value: LocalCompanyAuthorityResult<T>) {
                    if (value is LocalCompanyAuthorityResult.Value) discardOutput(value.value)
                }
                override fun clearInputs() {
                    accessInputs.clear()
                    originInputs.clear()
                }
            }
        }
        return when (outcome) {
            is AndroidOwnedResult.Value -> outcome.value
            is AndroidOwnedResult.Unavailable -> LocalCompanyAuthorityResult.Unavailable(
                LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, outcome.reason,
            )
        }
    }

    override suspend fun readOriginalSerialAuthority(): LocalCompanyAuthorityResult<NativeOriginalLocalSerialAuthority> =
        businessOperation(operational = true) { sameBusinessPublicationsNative().readOriginalSerialAuthority() }

    override suspend fun readOriginalSerialCustodyControl(): LocalCompanyAuthorityResult<OriginalLocalSerialCustodyControlV1> =
        serialCustodyOperation {
            // Authenticate the mandatory reservation and actual original P2 origin,
            // without requiring or minting business trust from a pending companion.
            sameBusinessPublicationsNative().readOriginalSerialCustody()
            serialCustodyControl ?: OriginalLocalSerialCustodyControlV1(owner).also { serialCustodyControl = it }
        }

    override suspend fun readOriginalSerialCustody(): LocalCompanyAuthorityResult<OriginalLocalSerialCustodyReferenceV1> =
        serialCustodyOperation { sameBusinessPublicationsNative().readOriginalSerialCustody() }

    override suspend fun recoverOriginalSerialCustody(originalActionId: DomainId): LocalCompanyAuthorityResult<OriginalLocalSerialCustodyReferenceV1> =
        serialCustodyOperation { sameBusinessPublicationsNative().recoverOriginalSerialCustody(originalActionId) }

    /** Lookup-only source recovery may precede Room qualification, never run in its frame. */
    private suspend fun <T> serialCustodyOperation(body: () -> T): LocalCompanyAuthorityResult<T> =
        businessOperation(operational = false) {
            if (!owner.historyClaimed.get() || owner.historyAnchor == null || owner.roomAndRecovery.roomFrame != null) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
            }
            body()
        }

    /** Shared native exclusion/watchdog, never IO inside a business transaction or a second key owner. */
    internal suspend fun <T> businessOperation(
        operational: Boolean,
        newIssuance: Boolean = false,
        secret: CharArray? = null,
        tracePublicationDelivery: Boolean = false,
        body: (CharArray?) -> T,
    ): LocalCompanyAuthorityResult<T> {
        val contextAction = synchronized(owner.contextGate) {
            when {
                owner.contextPhase == AndroidSelfOwnedInstallationLifetime.ContextPhase.CLOSED || owner.dataUseDeniedNoIo() ->
                    return LocalCompanyAuthorityResult.Unavailable(
                        LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, SelfOwnedInstallationFailureV1.NATIVE_RETIRED,
                    )
                owner.contextPhase == AndroidSelfOwnedInstallationLifetime.ContextPhase.TRANSFERRED -> false
                !operational && owner.contextPhase == AndroidSelfOwnedInstallationLifetime.ContextPhase.OPEN -> {
                    owner.contextPhase = AndroidSelfOwnedInstallationLifetime.ContextPhase.ACTION
                    true
                }
                else -> return LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, SelfOwnedInstallationFailureV1.BUSY,
                )
            }
        }
        try {
            return when (val outcome = owner.work.run {
                val owned = secret?.let {
                    if (!selfOwnedPasswordInput(it)) selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT)
                    it.copyOf().also { _ -> it.fill('\u0000') }
                }
                object : AndroidOwnedTask<LocalCompanyAuthorityResult<T>> {
                    override val traceCompletion: Boolean = tracePublicationDelivery
                    override fun execute(): LocalCompanyAuthorityResult<T> {
                        requireNotNull(owner.environment).requireExistingOriginalObservation()
                        owner.requireDataNative()
                        if (operational) {
                            val room = owner.roomAndRecovery
                            room.requireNotRetailCashierPreview()
                            val record = requireNotNull(owner.historyAnchor).snapshotOriginal().record
                            if (!owner.historyClaimed.get() || owner.originalPeer?.isCurrent() != true ||
                                room.roomDriver == null || room.roomFrame != null ||
                                record.nativeDatabase == null || record.parent == null ||
                                record.pending != null || record.issuerAcknowledgement == null
                            ) {
                                selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
                            }
                        }
                        if (newIssuance && !owner.newCeremoniesAllowedNoIo()) {
                            selfOwnedFail(SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN)
                        }
                        val result = try {
                            LocalCompanyAuthorityResult.Value(body(owned))
                        } catch (refusal: LocalCompanyAuthorityRefusal) {
                            LocalCompanyAuthorityResult.Unavailable(refusal.reason)
                        }
                        if (tracePublicationDelivery) {
                            try {
                                owner.work.platform.info("Native publication delivery: final-custody-entered")
                            } catch (_: Throwable) {
                                /* Diagnostic only. */
                            }
                        }
                        return try {
                            owner.requireDataNative(trace = tracePublicationDelivery)
                            if (tracePublicationDelivery) {
                                try {
                                    owner.work.platform.info("Native publication delivery: final-custody-returned")
                                } catch (_: Throwable) {
                                    /* Diagnostic only. */
                                }
                            }
                            result
                        } catch (failure: Throwable) {
                            discard(result)
                            throw failure
                        }
                    }
                    override fun discard(value: LocalCompanyAuthorityResult<T>) {
                        if (value is LocalCompanyAuthorityResult.Value) {
                            val output = value.value as? CompanyBusinessPublicationOutput ?: return
                            if (output.proposal.kind.isOriginalSerialKindV1()) output.discardUndeliveredSerialContent()
                        }
                    }
                    override fun clearInputs() { owned?.fill('\u0000') }
                }
            }) {
                is AndroidOwnedResult.Value -> outcome.value
                is AndroidOwnedResult.Unavailable -> LocalCompanyAuthorityResult.Unavailable(
                    LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE, outcome.reason,
                )
            }
        } finally {
            if (contextAction) owner.finishContextAction()
        }
    }
}
