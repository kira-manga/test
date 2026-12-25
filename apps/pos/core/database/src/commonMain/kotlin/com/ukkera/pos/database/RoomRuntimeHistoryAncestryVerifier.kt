package com.ukkera.pos.database

import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.security.NativeHistoryAttemptPhaseV2
import com.ukkera.pos.security.NativeHistoryDesiredRoleV2
import com.ukkera.pos.security.NativeHistoryOriginalIntentV2
import com.ukkera.pos.security.NativeHistoryRecordedHeadV2
import com.ukkera.pos.security.OriginalNativeHistorySnapshot
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SelfOwnedNativeRoomSettlement
import com.ukkera.pos.security.SelfOwnedNativeSqlDisposition
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Zero-write rooted settled-ancestry verification, founding-cohost witness staging,
 * and post-outer native settlement witness minting for [RoomRuntimeHistoryFrame].
 */
internal class RoomRuntimeHistoryAncestryVerifier(
    private val frame: RoomRuntimeHistoryFrame,
) {
    /** Authenticate that the exact committed founding account and local device admission rows are
     * present in [root] without restricting the installation to a single account or device. */
    internal suspend fun verifyRootedFoundingIdentityPresence(
        root: RuntimeStateTreeRootV1,
        nodes: RoomRuntimeHistoryStateNodes,
    ): Boolean {
        if (RuntimeHistoryStateValues.protectedMemberCount(root, nodes, RuntimeHistoryTableV2.ACCOUNT) < 1L ||
            RuntimeHistoryStateValues.protectedMemberCount(root, nodes, RuntimeHistoryTableV2.ADMISSION) < 1L) {
            return false
        }
        val foundingAccountKey = RuntimeHistoryStateValues.protectedAuthPhysicalKey(
            RuntimeHistoryTableV2.ACCOUNT, frame.coordinates.scope, frame.coordinates.firstActorId,
        )
        val foundingAccountPresent = try {
            RuntimeStateTreeV1.get(root, RuntimeHistoryStateValues.physicalKey(foundingAccountKey), nodes) is
                RuntimeStateTreePointResultV1.Present
        } finally {
            foundingAccountKey.fill(0)
        }
        if (!foundingAccountPresent) return false
        val deviceAdmissionKey = RuntimeHistoryStateValues.protectedAuthPhysicalKey(
            RuntimeHistoryTableV2.ADMISSION, frame.coordinates.scope, frame.coordinates.deviceId,
        )
        return try {
            RuntimeStateTreeV1.get(root, RuntimeHistoryStateValues.physicalKey(deviceAdmissionKey), nodes) is
                RuntimeStateTreePointResultV1.Present
        } finally {
            deviceAdmissionKey.fill(0)
        }
    }

    /** Authenticate the exact committed founding historical Start in [root] and bind its
     * certificate, source stamps, reservation fence, and assignment/epoch to this retained original.
     * Performs O(1) point reads only; never consults mutable current employee authorization state. */
    internal suspend fun verifyRootedFoundingHistoricalStart(
        parent: NativeHistoryRecordedHeadV2,
        root: RuntimeStateTreeRootV1,
        nodes: RoomRuntimeHistoryStateNodes,
        domain: NativeOriginalDomain,
        historicalStart: NativeOriginalJournalProvenanceV1.HistoricalStart,
        recordingOperationId: OperationId,
        masterSource: NativeOriginalJournalProvenanceV1.Source,
        clientSource: NativeOriginalJournalProvenanceV1.Source,
        canonicalRequirement: StoredBytes,
        certificateBytes: StoredBytes,
        maxStartSequence: Long,
    ): Boolean {
        if (maxStartSequence !in 1L..parent.historySequence ||
            historicalStart.originalActorId != frame.coordinates.firstActorId ||
            historicalStart.command != domain.command ||
            historicalStart.masterDeviceId != frame.coordinates.deviceId ||
            historicalStart.assignmentId != frame.coordinates.assignmentId ||
            historicalStart.epoch != frame.owner.originalAuthority.epoch) {
            return false
        }
        val certificate = try {
            PhysicalCommittedStartProjectionV1.parse(certificateBytes)
        } catch (_: IllegalArgumentException) {
            return false
        }
        if (certificate.scope != frame.coordinates.scope ||
            certificate.originalActorId != frame.coordinates.firstActorId ||
            certificate.intentOperationId != historicalStart.intentOperationId ||
            certificate.command != domain.command ||
            certificate.intentSemanticDigest != historicalStart.intentSemanticDigest ||
            certificate.domainProfile != domain.domainProfile ||
            certificate.startKind != domain.startKind ||
            certificate.assignmentId != historicalStart.assignmentId ||
            certificate.masterDeviceId != frame.coordinates.deviceId ||
            certificate.epoch != historicalStart.epoch ||
            certificate.sequence != historicalStart.sequence ||
            certificate.journalHash != historicalStart.journalHash ||
            certificate.resultDigest != historicalStart.resultDigest ||
            certificate.recordedAt != historicalStart.recordedAt ||
            certificate.requirementBytes != canonicalRequirement) {
            return false
        }
        val expectedSources = listOf(masterSource, clientSource)
        val stampByKey = certificate.sourceStamps.associateBy { it.key }
        if (stampByKey.size != 2) return false
        for (source in expectedSources) {
            val key = AggregateKey(PhysicalRecordingSourceProfileV1.KIND, source.allocationId)
            val stamp = stampByKey[key] ?: return false
            if (stamp.schema != PhysicalRecordingSourceProfileV1.SCHEMA ||
                stamp.generation != Revision(1) ||
                stamp.payloadDigest != source.sourcePayloadDigest) {
                return false
            }
        }
        val startOriginalProof = try {
            RuntimeStateTreeV1.get(root, RuntimeHistoryStateValues.originalKey(DomainId(historicalStart.intentOperationId.value)), nodes)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) { null }
        val startOriginalEntry = (startOriginalProof as? RuntimeStateTreePointResultV1.Present)?.entry ?: return false
        val startJournalProof = try {
            RuntimeStateTreeV1.get(root, RuntimeHistoryStateValues.journalOperationKey(historicalStart.intentOperationId), nodes)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) { null }
        val startJournalEntry = (startJournalProof as? RuntimeStateTreePointResultV1.Present)?.entry ?: return false
        val startOriginalReader = HistoryBinaryReaderV2(startOriginalEntry.unsafeValue(), RuntimeHistoryStateValues.ORIGINAL_VALUE_BYTES)
        val startHistSeq: Long
        val startEpoch: Long
        val startCmdSeq: Long
        val startJournalHash: PayloadDigest
        try {
            startHistSeq = startOriginalReader.long()
            startEpoch = startOriginalReader.long()
            startCmdSeq = startOriginalReader.long()
            startJournalHash = startOriginalReader.digest()
            startOriginalReader.digest()
            startOriginalReader.end()
        } catch (_: Exception) {
            return false
        } finally {
            startOriginalReader.clear()
        }
        val startJournalReader = HistoryBinaryReaderV2(startJournalEntry.unsafeValue(), 8)
        val startJournalHistSeq = try {
            startJournalReader.long().also { startJournalReader.end() }
        } catch (_: Exception) {
            return false
        } finally {
            startJournalReader.clear()
        }
        if (startHistSeq !in 1L..maxStartSequence ||
            startJournalHistSeq != startHistSeq ||
            startEpoch != historicalStart.epoch.value ||
            startCmdSeq != historicalStart.sequence.value ||
            startJournalHash != historicalStart.journalHash) {
            return false
        }
        val startEvent = try {
            authenticateSettledEventForAncestry(startHistSeq, parent, root, nodes)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) { null } ?: return false
        val sh = startEvent.header
        val expectedStartOriginalValue = RuntimeHistoryStateValues.originalValue(sh)
        val startOriginalMatches = try {
            startOriginalEntry.unsafeValue().contentEquals(expectedStartOriginalValue)
        } finally {
            expectedStartOriginalValue.fill(0)
        }
        if (!startOriginalMatches ||
            sh.purpose != RuntimeWritePurposeV2.COMMAND_APPLY ||
            sh.scope != frame.scopeKey ||
            sh.commandEpoch != historicalStart.epoch.value ||
            sh.commandSequence != historicalStart.sequence.value ||
            sh.commandDigest != historicalStart.journalHash ||
            sh.assignmentId != historicalStart.assignmentId) {
            return false
        }
        val start = try {
            readAuthenticatedSettledOriginalEvidence(
                historicalStart.intentOperationId, startEpoch, startCmdSeq, startJournalHash,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) { null } ?: return false
        if (!start.committed ||
            start.nativeOriginalProvenance != null ||
            start.scope != frame.coordinates.scope ||
            start.operationId != historicalStart.intentOperationId ||
            start.originalActorId != frame.coordinates.firstActorId ||
            start.command != domain.command ||
            start.semanticDigest != historicalStart.intentSemanticDigest ||
            start.authenticationId != historicalStart.authenticationId ||
            start.policyRevision != historicalStart.policyRevision ||
            start.assignmentId != historicalStart.assignmentId ||
            start.authorityEpoch != historicalStart.epoch ||
            start.sequence != historicalStart.sequence ||
            start.journalHash != historicalStart.journalHash ||
            start.resultHash != historicalStart.resultDigest ||
            start.recordedAt != historicalStart.recordedAt) {
            return false
        }
        for (source in expectedSources) {
            val key = AggregateKey(PhysicalRecordingSourceProfileV1.KIND, source.allocationId)
            val written = start.aggregateWrites.singleOrNull { it.key == key } ?: return false
            if (written.storageGeneration != Revision(1) ||
                written.schema != PhysicalRecordingSourceProfileV1.SCHEMA ||
                written.payloadDigest != source.sourcePayloadDigest ||
                sha256(written.payload.bytes()) != source.sourcePayloadDigest) {
                return false
            }
        }
        if (start.aggregateWrites.singleOrNull { it.key == ReservedOperations.key(recordingOperationId) } == null) {
            return false
        }
        return true
    }

    /** Narrow founding-cohost retail (`RETAIL_PAYMENT_V3` or `RETAIL_REFUND_V3`) KNOWN check
     * against the settled parent root. */
    private suspend fun verifyFoundingCohostRetailWitnessCut(
        caller: TransactionView,
        projection: NativeOriginalProjection,
        authority: AuthorityIdentity,
    ): Pair<NativeHistoryRecordedHeadV2, RuntimeStateTreeRootV1>? {
        if (!NativeOriginalStableSettlementIdentity.supportsDomain(projection.domain) ||
            projection.evidenceKind != NativeOriginalEvidenceKind.KNOWN) return null
        val record = frame.native.original.record
        if (record.pending != null || record.parent == null || record.firstChild == null ||
            record.receipt == null || record.issuerAcknowledgement == null ||
            record.roleIntent?.role != NativeHistoryDesiredRoleV2.RUN ||
            record.attempt?.phase != NativeHistoryAttemptPhaseV2.COMPLETED ||
            record.retiredAttempts.any { it.issuerRetirementDigest == null }) return null
        if (projection.scope != frame.coordinates.scope ||
            projection.originalActorId != frame.coordinates.firstActorId ||
            projection.masterSource.installationId != frame.coordinates.installationId ||
            projection.clientSource.installationId != frame.coordinates.installationId ||
            projection.masterSource.deviceId != frame.coordinates.deviceId ||
            projection.clientSource.deviceId != frame.coordinates.deviceId ||
            authority != frame.originalAuthority) return null
        val parent = frame.checkpointReader.requireNativeOriginalCut(caller, projection.domain)
        val root = RuntimeHistoryStateValues.requireRoot(frame.checkpointReader.readStateCheckpoint(parent))
        val nodes = RoomRuntimeHistoryStateNodes(frame.connection)
        if (!verifyRootedFoundingIdentityPresence(root, nodes)) return null
        check(frame.checkpointReader.requireNativeOriginalCut(caller, projection.domain) == parent)
        return parent to root
    }

    internal suspend fun stageFreshCohostImportSettlementCandidate(
        caller: TransactionView,
        projection: NativeOriginalProjection,
        provenance: NativeOriginalJournalProvenanceV1,
        retained: NativeOriginalRetained,
        semanticDigest: PayloadDigest,
        authority: AuthorityIdentity,
    ) {
        check(frame.nativeOriginalSettlementCandidate == null)
        if (!NativeOriginalStableSettlementIdentity.supportsDomain(projection.domain)) return
        frame.checkpointReader.requireNativeOriginalCut(caller, projection.domain)
        try {
            val (parent, root) = verifyFoundingCohostRetailWitnessCut(caller, projection, authority) ?: return
            val bodyDigest = sha256(retained.originalBody.bytes())
            val certificateDigest = sha256(retained.certificate.bytes())
            val requirementDigest = sha256(retained.canonicalRequirement.bytes())
            if (provenance.scope != frame.coordinates.scope ||
                provenance.historicalStart.originalActorId != frame.coordinates.firstActorId ||
                provenance.historicalStart.intentOperationId != projection.intentOperationId ||
                provenance.nativeOriginal.recordingOperationId != projection.recordingOperationId ||
                provenance.nativeOriginal.originalBodyDigest != bodyDigest ||
                provenance.nativeOriginal.certificateDigest != certificateDigest ||
                provenance.nativeOriginal.requirementDigest != requirementDigest ||
                provenance.nativeOriginal.originalSemanticDigest != semanticDigest ||
                provenance.nativeOriginal.masterSource != projection.masterSource ||
                provenance.nativeOriginal.clientSource != projection.clientSource ||
                provenance.currentWriter.installationId != frame.coordinates.installationId ||
                provenance.currentWriter.masterDeviceId != frame.coordinates.deviceId ||
                provenance.currentWriter.assignmentId != authority.assignmentId ||
                provenance.currentWriter.epoch != authority.epoch) return
            val nodes = RoomRuntimeHistoryStateNodes(frame.connection)
            if (!verifyRootedFoundingHistoricalStart(
                    parent = parent,
                    root = root,
                    nodes = nodes,
                    domain = projection.domain,
                    historicalStart = provenance.historicalStart,
                    recordingOperationId = projection.recordingOperationId,
                    masterSource = projection.masterSource,
                    clientSource = projection.clientSource,
                    canonicalRequirement = retained.canonicalRequirement,
                    certificateBytes = retained.certificate,
                    maxStartSequence = parent.historySequence,
                )) return
            check(frame.checkpointReader.requireNativeOriginalCut(caller, projection.domain) == parent)
            frame.nativeOriginalSettlementCandidate = NativeOriginalSettlementCandidate.FreshImport(
                projection = projection,
                provenance = provenance,
                originalBodyDigest = bodyDigest,
                certificateDigest = certificateDigest,
                requirementDigest = requirementDigest,
                originalSemanticDigest = semanticDigest,
                foundingActorId = frame.coordinates.firstActorId,
                authority = authority,
            )
        } catch (cancelled: CancellationException) {
            frame.nativeOriginalSettlementCandidate = null
            throw cancelled
        } catch (denied: PhysicalRecordingFinalDenied) {
            frame.nativeOriginalSettlementCandidate = null
            throw denied
        } catch (_: Exception) {
            frame.nativeOriginalSettlementCandidate = null
        }
    }

    internal suspend fun stageSameCutCohostAlreadyPresentCandidate(
        caller: TransactionView,
        projection: NativeOriginalProjection,
        existing: RetainedCommandEvidence,
        retained: NativeOriginalRetained,
        semanticDigest: PayloadDigest,
        authority: AuthorityIdentity,
    ) {
        check(frame.nativeOriginalSettlementCandidate == null)
        if (!NativeOriginalStableSettlementIdentity.supportsDomain(projection.domain)) return
        frame.checkpointReader.requireNativeOriginalCut(caller, projection.domain)
        try {
            val (parent, root) = verifyFoundingCohostRetailWitnessCut(caller, projection, authority) ?: return
            val provenance = existing.nativeOriginalProvenance ?: return
            val bodyDigest = sha256(retained.originalBody.bytes())
            val certificateDigest = sha256(retained.certificate.bytes())
            val requirementDigest = sha256(retained.canonicalRequirement.bytes())
            if (!existing.committed || existing.scope != frame.coordinates.scope ||
                existing.operationId != projection.recordingOperationId ||
                existing.originalActorId != frame.coordinates.firstActorId ||
                existing.command != projection.domain.command ||
                existing.normalized != retained.originalBody ||
                existing.semanticDigest != semanticDigest ||
                existing.assignmentId != authority.assignmentId ||
                existing.authorityEpoch != authority.epoch ||
                provenance.scope != frame.coordinates.scope ||
                provenance.historicalStart.originalActorId != frame.coordinates.firstActorId ||
                provenance.historicalStart.intentOperationId != projection.intentOperationId ||
                provenance.nativeOriginal.recordingOperationId != projection.recordingOperationId ||
                provenance.nativeOriginal.originalBodyDigest != bodyDigest ||
                provenance.nativeOriginal.certificateDigest != certificateDigest ||
                provenance.nativeOriginal.requirementDigest != requirementDigest ||
                provenance.nativeOriginal.originalSemanticDigest != semanticDigest ||
                provenance.nativeOriginal.masterSource != projection.masterSource ||
                provenance.nativeOriginal.clientSource != projection.clientSource ||
                provenance.currentWriter.installationId != frame.coordinates.installationId ||
                provenance.currentWriter.masterDeviceId != frame.coordinates.deviceId ||
                provenance.currentWriter.assignmentId != authority.assignmentId ||
                provenance.currentWriter.epoch != authority.epoch) return
            val nodes = RoomRuntimeHistoryStateNodes(frame.connection)
            RuntimeHistoryStateValues.verifyRetainedOriginal(
                root = root,
                nodes = nodes,
                scope = frame.coordinates.scope,
                maxHistorySequence = parent.historySequence,
                operationId = existing.operationId,
                original = RetainedOriginalV2.Legacy(existing),
            )
            val proof = RuntimeStateTreeV1.get(root, RuntimeHistoryStateValues.originalKey(DomainId(existing.operationId.value)), nodes)
                as? RuntimeStateTreePointResultV1.Present ?: return
            val reader = HistoryBinaryReaderV2(proof.entry.unsafeValue(), RuntimeHistoryStateValues.ORIGINAL_VALUE_BYTES)
            val eventSequence = try { reader.long() } finally { reader.clear() }
            val event = frame.checkpointReader.checkpointEventInternal(eventSequence, root, nodes)
            val header = event.header
            if (!proof.entry.unsafeValue().contentEquals(RuntimeHistoryStateValues.originalValue(header)) ||
                header.purpose != RuntimeWritePurposeV2.COMMAND_APPLY ||
                header.commandEpoch != existing.authorityEpoch.value ||
                header.commandSequence != existing.sequence.value ||
                header.commandDigest != existing.journalHash ||
                header.assignmentId != existing.assignmentId) return
            if (!verifyRootedFoundingHistoricalStart(
                    parent = parent,
                    root = root,
                    nodes = nodes,
                    domain = projection.domain,
                    historicalStart = provenance.historicalStart,
                    recordingOperationId = projection.recordingOperationId,
                    masterSource = projection.masterSource,
                    clientSource = projection.clientSource,
                    canonicalRequirement = retained.canonicalRequirement,
                    certificateBytes = retained.certificate,
                    maxStartSequence = header.sequence - 1L,
                )) return
            check(frame.checkpointReader.requireNativeOriginalCut(caller, projection.domain) == parent)
            frame.nativeOriginalSettlementCandidate = NativeOriginalSettlementCandidate.SameCutAlreadyPresent(
                projection = projection,
                provenance = provenance,
                originalBodyDigest = bodyDigest,
                certificateDigest = certificateDigest,
                requirementDigest = requirementDigest,
                originalSemanticDigest = semanticDigest,
                foundingActorId = frame.coordinates.firstActorId,
                authority = authority,
                retainedEventSequence = header.sequence,
                retainedEventDigest = event.digest,
                retainedJournalHash = existing.journalHash,
                retainedCommandSequence = existing.sequence,
                parentCutHead = parent,
                parentStateRootDigest = root.digest,
            )
        } catch (cancelled: CancellationException) {
            frame.nativeOriginalSettlementCandidate = null
            throw cancelled
        } catch (denied: PhysicalRecordingFinalDenied) {
            frame.nativeOriginalSettlementCandidate = null
            throw denied
        } catch (_: Exception) {
            frame.nativeOriginalSettlementCandidate = null
        }
    }

    internal fun mintImportSettlementWitnessAfterOuter(
        settlement: SelfOwnedNativeRoomSettlement,
        beforeOriginal: OriginalNativeHistorySnapshot,
        bodyResult: NativeOriginalHistoryBodyResult,
        invocation: NativeOriginalIntakeInvocation,
        lease: NativeOriginalRetainedLease,
    ): NativeOriginalImportSettlementWitness? = try {
        val candidate = frame.nativeOriginalSettlementCandidate
        val record = settlement.original.record
        val settledParent = record.parent
        if (candidate == null || settledParent == null || !frame.isFinishedPhase() ||
            frame.originalInvocation !== invocation || frame.originalLease !== lease ||
            lease.invocation !== invocation || invocation.denied ||
            record.pending != null || record.firstChild == null || record.receipt == null ||
            record.issuerAcknowledgement == null ||
            record.roleIntent?.role != NativeHistoryDesiredRoleV2.RUN ||
            record.attempt?.phase != NativeHistoryAttemptPhaseV2.COMPLETED ||
            record.retiredAttempts.any { it.issuerRetirementDigest == null } ||
            settlement.original.lifetimeId != beforeOriginal.lifetimeId ||
            record.allocation.digest != beforeOriginal.record.allocation.digest) {
            null
        } else when (candidate) {
            is NativeOriginalSettlementCandidate.FreshImport -> {
                val child = frame.receiptMembershipChild
                val settledRoot = frame.receiptMembershipCheckpointRoot
                if (child == null || settledRoot == null || frame.zeroWritePrepared ||
                    bodyResult != NativeOriginalHistoryBodyResult.IMPORTED ||
                    settlement.disposition != SelfOwnedNativeSqlDisposition.COMMITTED ||
                    frame.captures.slot !is FrameEvidenceSlot.NativeOriginal || settledParent != child) {
                    null
                } else {
                    val stable = NativeOriginalStableSettlementIdentity(
                        domain = candidate.projection.domain,
                        scope = candidate.projection.scope,
                        installationId = frame.coordinates.installationId,
                        installationGenesisDigest = settledParent.installationGenesisDigest,
                        authorityAssignmentId = candidate.authority.assignmentId,
                        authorityDeviceId = candidate.authority.deviceId,
                        authorityEpoch = candidate.authority.epoch,
                        foundingActorId = candidate.foundingActorId,
                        intentOperationId = candidate.projection.intentOperationId,
                        recordingOperationId = candidate.projection.recordingOperationId,
                        originalSemanticDigest = candidate.originalSemanticDigest,
                        originalBodyDigest = candidate.originalBodyDigest,
                        certificateDigest = candidate.certificateDigest,
                        requirementDigest = candidate.requirementDigest,
                        masterSource = candidate.projection.masterSource,
                        clientSource = candidate.projection.clientSource,
                        originalRuntimeParent = candidate.provenance.runtimeParent,
                        settledEventSequence = settledParent.historySequence,
                        settledEventDigest = settledParent.historyDigest,
                        retainedJournalHash = settledParent.commandDigest,
                        retainedCommandSequence = JournalSequence(settledParent.commandSequence),
                    )
                    NativeOriginalImportSettlementWitness(
                        ownerSource = invocation.source,
                        invocation = invocation,
                        lease = lease,
                        stage = NativeOriginalSettlementStage.IMPORT_SETTLED,
                        path = NativeOriginalSettlementPath.FRESH_IMPORT,
                        stableIdentity = stable,
                        provenance = candidate.provenance,
                        observedCutHead = settledParent,
                        observedCutStateRootDigest = settledRoot.digest,
                        storeIncarnationId = invocation.storeIncarnationId,
                        serviceIncarnationId = invocation.serviceIncarnationId,
                        invocationId = invocation.invocationId,
                        leaseId = lease.leaseId,
                    )
                }
            }
            is NativeOriginalSettlementCandidate.SameCutAlreadyPresent -> {
                if (!frame.zeroWritePrepared ||
                    bodyResult != NativeOriginalHistoryBodyResult.ALREADY_PRESENT ||
                    settlement.disposition != SelfOwnedNativeSqlDisposition.COMMITTED ||
                    frame.captures.slot is FrameEvidenceSlot.NativeOriginal ||
                    frame.receiptMembershipChild != null ||
                    frame.receiptMembershipCheckpointRoot != null ||
                    settlement.original.recordDigest != beforeOriginal.recordDigest ||
                    settledParent != candidate.parentCutHead ||
                    settledParent != beforeOriginal.record.parent) {
                    null
                } else {
                    val stable = NativeOriginalStableSettlementIdentity(
                        domain = candidate.projection.domain,
                        scope = candidate.projection.scope,
                        installationId = frame.coordinates.installationId,
                        installationGenesisDigest = settledParent.installationGenesisDigest,
                        authorityAssignmentId = candidate.authority.assignmentId,
                        authorityDeviceId = candidate.authority.deviceId,
                        authorityEpoch = candidate.authority.epoch,
                        foundingActorId = candidate.foundingActorId,
                        intentOperationId = candidate.projection.intentOperationId,
                        recordingOperationId = candidate.projection.recordingOperationId,
                        originalSemanticDigest = candidate.originalSemanticDigest,
                        originalBodyDigest = candidate.originalBodyDigest,
                        certificateDigest = candidate.certificateDigest,
                        requirementDigest = candidate.requirementDigest,
                        masterSource = candidate.projection.masterSource,
                        clientSource = candidate.projection.clientSource,
                        originalRuntimeParent = candidate.provenance.runtimeParent,
                        settledEventSequence = candidate.retainedEventSequence,
                        settledEventDigest = candidate.retainedEventDigest,
                        retainedJournalHash = candidate.retainedJournalHash,
                        retainedCommandSequence = candidate.retainedCommandSequence,
                    )
                    NativeOriginalImportSettlementWitness(
                        ownerSource = invocation.source,
                        invocation = invocation,
                        lease = lease,
                        stage = NativeOriginalSettlementStage.IMPORT_SETTLED,
                        path = NativeOriginalSettlementPath.SAME_CUT_ALREADY_PRESENT,
                        stableIdentity = stable,
                        provenance = candidate.provenance,
                        observedCutHead = settledParent,
                        observedCutStateRootDigest = candidate.parentStateRootDigest,
                        storeIncarnationId = invocation.storeIncarnationId,
                        serviceIncarnationId = invocation.serviceIncarnationId,
                        invocationId = invocation.invocationId,
                        leaseId = lease.leaseId,
                    )
                }
            }
        }
    } catch (_: Exception) {
        null
    }

    internal suspend fun verifySettledOriginalAncestry(
        query: NativeOriginalSettledAncestryQuery,
        retailInterpreters: Map<NativeOriginalDomain, NativeOriginalImportInterpreter>,
    ): Pair<NativeOriginalSettledAncestryVerification.Reason?, RoomRuntimeHistoryFrame.VerifiedSettledAncestryPoint?> {
        currentCoroutineContext().ensureActive()
        if (!frame.owner.operational) return NativeOriginalSettledAncestryVerification.Reason.OWNER_UNAVAILABLE to null
        val original = frame.native.original
        val record = original.record
        val liveParent = record.parent
            ?: return NativeOriginalSettledAncestryVerification.Reason.OWNER_UNAVAILABLE to null
        if (record.pending != null || record.issuerAcknowledgement == null ||
            record.firstChild == null || record.receipt == null ||
            record.roleIntent?.role != NativeHistoryDesiredRoleV2.RUN ||
            record.attempt?.phase != NativeHistoryAttemptPhaseV2.COMPLETED ||
            record.retiredAttempts.any { it.issuerRetirementDigest == null }) {
            return NativeOriginalSettledAncestryVerification.Reason.OWNER_UNAVAILABLE to null
        }
        if (query.scope != frame.coordinates.scope ||
            query.installationId != frame.coordinates.installationId ||
            query.installationGenesisDigest != liveParent.installationGenesisDigest ||
            query.authorityAssignmentId != frame.coordinates.assignmentId ||
            query.authorityDeviceId != frame.coordinates.deviceId ||
            query.authorityEpoch != frame.owner.originalAuthority.epoch ||
            query.foundingActorId != frame.coordinates.firstActorId) {
            return NativeOriginalSettledAncestryVerification.Reason.GENESIS_OR_OWNER_MISMATCH to null
        }
        val anchor = query.anchorObservedHead
        if (liveParent.historySequence < anchor.historySequence) {
            return NativeOriginalSettledAncestryVerification.Reason.HISTORY_CUT_ROLLBACK to null
        }
        val liveRoot = try {
            RuntimeHistoryStateValues.requireRoot(frame.checkpointReader.readStateCheckpoint(liveParent))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return NativeOriginalSettledAncestryVerification.Reason.OWNER_UNAVAILABLE to null
        }
        val nodes = RoomRuntimeHistoryStateNodes(frame.connection)
        if (!verifyRootedFoundingIdentityPresence(liveRoot, nodes)) {
            return NativeOriginalSettledAncestryVerification.Reason.GENESIS_OR_OWNER_MISMATCH to null
        }
        // 1. Prove exact anchor head and checkpoint state root in the live settled chain.
        if (liveParent.historySequence == anchor.historySequence) {
            if (liveParent != anchor || liveRoot.digest != query.anchorObservedStateRootDigest) {
                return NativeOriginalSettledAncestryVerification.Reason.ANCHOR_HEAD_OR_ROOT_MISMATCH to null
            }
        } else {
            val anchorEvent = try {
                authenticateSettledEventForAncestry(anchor.historySequence, liveParent, liveRoot, nodes)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { null }
                ?: return NativeOriginalSettledAncestryVerification.Reason.ANCHOR_HEAD_OR_ROOT_MISMATCH to null
            val h = anchorEvent.header
            if (anchorEvent.digest != anchor.historyDigest ||
                h.sequence != anchor.historySequence ||
                h.installationGenesisDigest != anchor.installationGenesisDigest ||
                h.commandEpoch != anchor.commandEpoch ||
                h.commandSequence != anchor.commandSequence ||
                h.commandDigest != anchor.commandDigest ||
                h.roleCommitment != anchor.roleCommitment ||
                h.recoveryCommitment != anchor.recoveryCommitment ||
                h.checkpoint?.root != query.anchorObservedStateRootDigest) {
                return NativeOriginalSettledAncestryVerification.Reason.ANCHOR_HEAD_OR_ROOT_MISMATCH to null
            }
        }
        // 2. Prove every settled original identity via rooted RETAINED_ORIGINAL, JOURNAL_OPERATION,
        //    HISTORY_EVENT, selected-event authenticated native-original capsule, rooted committed
        //    operation_result + journal_envelope, KNOWN projection, and full identity reconstruction.
        val settled = query.settledIdentities.sortedBy { it.clientSource.allocationId.value }
        val verifiedDigests = ArrayList<PayloadDigest>(settled.size)
        for (id in settled) {
            currentCoroutineContext().ensureActive()
            if (!NativeOriginalStableSettlementIdentity.supportsDomain(id.domain) ||
                id.settledEventSequence > liveParent.historySequence ||
                id.retainedCommandSequence.value > liveParent.commandSequence) {
                return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            }
            val interpreter = retailInterpreters[id.domain]
            if (interpreter == null || interpreter.domain != id.domain) {
                return NativeOriginalSettledAncestryVerification.Reason.OWNER_UNAVAILABLE to null
            }
            val originalProof = try {
                RuntimeStateTreeV1.get(liveRoot, RuntimeHistoryStateValues.originalKey(DomainId(id.recordingOperationId.value)), nodes)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { null }
            val originalEntry = (originalProof as? RuntimeStateTreePointResultV1.Present)?.entry
                ?: return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            val journalProof = try {
                RuntimeStateTreeV1.get(liveRoot, RuntimeHistoryStateValues.journalOperationKey(id.recordingOperationId), nodes)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { null }
            val journalEntry = (journalProof as? RuntimeStateTreePointResultV1.Present)?.entry
                ?: return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            val originalReader = HistoryBinaryReaderV2(originalEntry.unsafeValue(), RuntimeHistoryStateValues.ORIGINAL_VALUE_BYTES)
            val originalHistSeq: Long
            val originalEpoch: Long
            val originalCmdSeq: Long
            val originalJournalHash: PayloadDigest
            try {
                originalHistSeq = originalReader.long()
                originalEpoch = originalReader.long()
                originalCmdSeq = originalReader.long()
                originalJournalHash = originalReader.digest()
                originalReader.digest()
                originalReader.end()
            } catch (_: Exception) {
                return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            } finally {
                originalReader.clear()
            }
            val journalReader = HistoryBinaryReaderV2(journalEntry.unsafeValue(), 8)
            val journalHistSeq = try {
                journalReader.long().also { journalReader.end() }
            } catch (_: Exception) {
                return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            } finally {
                journalReader.clear()
            }
            if (originalHistSeq != id.settledEventSequence ||
                journalHistSeq != id.settledEventSequence ||
                originalEpoch != id.authorityEpoch.value ||
                originalCmdSeq != id.retainedCommandSequence.value ||
                originalJournalHash != id.retainedJournalHash) {
                return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            }
            val settledEvent = try {
                authenticateSettledEventForAncestry(id.settledEventSequence, liveParent, liveRoot, nodes)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { null }
                ?: return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            val eh = settledEvent.header
            val expectedOriginalValue = RuntimeHistoryStateValues.originalValue(eh)
            val originalValueMatches = try {
                originalEntry.unsafeValue().contentEquals(expectedOriginalValue)
            } finally {
                expectedOriginalValue.fill(0)
            }
            if (!originalValueMatches ||
                settledEvent.digest != id.settledEventDigest ||
                eh.purpose != RuntimeWritePurposeV2.COMMAND_APPLY ||
                eh.scope != frame.scopeKey ||
                eh.commandEpoch != id.authorityEpoch.value ||
                eh.commandSequence != id.retainedCommandSequence.value ||
                eh.commandDigest != id.retainedJournalHash ||
                eh.parentSequence != id.originalRuntimeParent.sequence.value ||
                eh.parentDigest != id.originalRuntimeParent.frameHash) {
                return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            }
            val (nativeIntent, imported) = try {
                readAuthenticatedNativeOriginalCapsule(eh)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { null }
                ?: return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            val prov = imported.provenance
            if (nativeIntent.purposeTag != RuntimeWritePurposeV2.COMMAND_APPLY.tag ||
                nativeIntent.originalOperationId != DomainId(imported.producer.operationId.value) ||
                nativeIntent.originalRequestId != DomainId(imported.producer.operationId.value) ||
                nativeIntent.originalActorId != imported.producer.originalActorId ||
                nativeIntent.originalRequestDigest != imported.producer.semanticDigest ||
                imported.scope != frame.coordinates.scope ||
                imported.producer.command != id.domain.command ||
                prov.nativeOriginal.domainProfile != id.domain.domainProfile ||
                prov.historicalStart.originalActorId != frame.coordinates.firstActorId ||
                prov.currentWriter.installationId != frame.coordinates.installationId ||
                prov.currentWriter.masterDeviceId != frame.coordinates.deviceId ||
                prov.currentWriter.assignmentId != frame.coordinates.assignmentId ||
                prov.currentWriter.epoch != frame.owner.originalAuthority.epoch ||
                prov.runtimeParent.sequence.value != eh.parentSequence ||
                prov.runtimeParent.frameHash != eh.parentDigest) {
                return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            }
            val retained = try {
                readAuthenticatedSettledOriginalEvidence(id.recordingOperationId, originalEpoch, originalCmdSeq, originalJournalHash)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { null }
                ?: return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            if (!retained.committed ||
                retained.scope != imported.scope ||
                retained.operationId != imported.producer.operationId ||
                retained.originalActorId != imported.producer.originalActorId ||
                retained.command != imported.producer.command ||
                retained.semanticDigest != imported.producer.semanticDigest ||
                retained.assignmentId != frame.coordinates.assignmentId ||
                retained.authorityEpoch != frame.owner.originalAuthority.epoch ||
                retained.sequence.value != eh.commandSequence ||
                retained.journalHash != eh.commandDigest ||
                retained.nativeOriginalProvenance != prov) {
                return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            }
            val actualBodyDigest = sha256(retained.normalized.bytes())
            val actualSemanticDigest = semanticDigest(
                retained.scope, retained.originalActorId, retained.command, retained.normalized,
            )
            val actualRequirementDigest = sha256(imported.canonicalRequirement.bytes())
            val actualCertificateDigest = sha256(imported.certificate.bytes())
            if (actualBodyDigest != prov.nativeOriginal.originalBodyDigest ||
                actualSemanticDigest != prov.nativeOriginal.originalSemanticDigest ||
                actualRequirementDigest != prov.nativeOriginal.requirementDigest ||
                actualCertificateDigest != prov.nativeOriginal.certificateDigest) {
                return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            }
            val evidenceKind = try {
                interpreter.classifySettledBody(imported.canonicalRequirement, retained.normalized)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                NativeOriginalEvidenceKind.UNKNOWN
            }
            if (evidenceKind != NativeOriginalEvidenceKind.KNOWN) {
                return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            }
            if (!verifyRootedFoundingHistoricalStart(
                    parent = liveParent,
                    root = liveRoot,
                    nodes = nodes,
                    domain = id.domain,
                    historicalStart = prov.historicalStart,
                    recordingOperationId = prov.nativeOriginal.recordingOperationId,
                    masterSource = prov.nativeOriginal.masterSource,
                    clientSource = prov.nativeOriginal.clientSource,
                    canonicalRequirement = imported.canonicalRequirement,
                    certificateBytes = imported.certificate,
                    maxStartSequence = eh.sequence - 1L,
                )) {
                return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            }
            val reconstructed = try {
                NativeOriginalStableSettlementIdentity(
                    domain = id.domain,
                    scope = imported.scope,
                    installationId = prov.currentWriter.installationId,
                    installationGenesisDigest = liveParent.installationGenesisDigest,
                    authorityAssignmentId = prov.currentWriter.assignmentId,
                    authorityDeviceId = prov.currentWriter.masterDeviceId,
                    authorityEpoch = prov.currentWriter.epoch,
                    foundingActorId = prov.historicalStart.originalActorId,
                    intentOperationId = prov.historicalStart.intentOperationId,
                    recordingOperationId = prov.nativeOriginal.recordingOperationId,
                    originalSemanticDigest = actualSemanticDigest,
                    originalBodyDigest = actualBodyDigest,
                    certificateDigest = actualCertificateDigest,
                    requirementDigest = actualRequirementDigest,
                    masterSource = prov.nativeOriginal.masterSource,
                    clientSource = prov.nativeOriginal.clientSource,
                    originalRuntimeParent = prov.runtimeParent,
                    settledEventSequence = eh.sequence,
                    settledEventDigest = settledEvent.digest,
                    retainedJournalHash = retained.journalHash,
                    retainedCommandSequence = retained.sequence,
                )
            } catch (_: IllegalArgumentException) {
                return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            }
            if (reconstructed != id || reconstructed.stableIdentityDigest != id.stableIdentityDigest) {
                return NativeOriginalSettledAncestryVerification.Reason.SETTLED_ORIGINAL_UNPROVEN to null
            }
            verifiedDigests += reconstructed.stableIdentityDigest
        }
        return null to RoomRuntimeHistoryFrame.VerifiedSettledAncestryPoint(
            nativeLifetimeId = original.lifetimeId,
            originalRecordDigest = original.recordDigest,
            liveSettledHead = liveParent,
            liveStateRootDigest = liveRoot.digest,
            verifiedIdentityDigests = verifiedDigests.toList(),
        )
    }

    private suspend fun readAuthenticatedNativeOriginalCapsule(
        header: RuntimeHistoryEventHeaderV2,
    ): Pair<NativeHistoryOriginalIntentV2, RuntimeNativeOriginalImportEvidenceV1>? {
        val capsule = RuntimeHistoryCapsule(header, capsuleOnly = true)
        try {
            val first = (header.imageBytes / RuntimeHistoryProfileV2.MAX_CHUNK_BYTES).toInt()
            for (ordinal in first until header.chunkCount) {
                currentCoroutineContext().ensureActive()
                val chunk: RuntimeHistoryChunkRowV2 = frame.connection.usePrepared<RuntimeHistoryChunkRowV2?>(
                    "SELECT typeof(digest),length(digest),digest,typeof(bytes),length(bytes),bytes " +
                        "FROM runtime_history_chunk_v2 WHERE sequence=? AND ordinal=?",
                ) { s ->
                    s.bindLong(1, header.sequence)
                    s.bindLong(2, ordinal.toLong())
                    if (!s.step()) return@usePrepared null
                    check(
                        s.getText(0) == "text" && s.getColumnType(1) == 1 && s.getLong(1) == 64L &&
                            s.getColumnType(2) == 3 && s.getText(3) == "blob" && s.getColumnType(4) == 1 &&
                            s.getLong(4) in 1L..RuntimeHistoryProfileV2.MAX_CHUNK_BYTES.toLong() && s.getColumnType(5) == 4,
                    )
                    val stored = s.getBlob(5)
                    val bytes = try {
                        check(stored.size.toLong() == s.getLong(4))
                        StorageBlobCompressionV1.decodeHistoryChunk(stored)
                    } catch (failure: Throwable) {
                        stored.fill(0)
                        throw failure
                    }
                    if (bytes !== stored) stored.fill(0)
                    try {
                        val digest = s.getText(2)
                        check(RuntimeHistoryCodecV2.chunkDigest(header.sequence, ordinal, bytes).value == digest && !s.step())
                        RuntimeHistoryChunkRowV2(header.sequence, ordinal, digest, bytes)
                    } catch (failure: Throwable) {
                        bytes.fill(0)
                        throw failure
                    }
                } ?: return null
                try {
                    capsule.append(chunk)
                } finally {
                    chunk.bytes.fill(0)
                }
            }
            val intent = capsule.finish()
            if (!RuntimeNativeOriginalImportEvidenceCodec.hasProfile(capsule.facts)) return null
            val evidence = RuntimeNativeOriginalImportEvidenceCodec.decode(capsule.facts)
            return intent to evidence
        } finally {
            capsule.clear()
        }
    }

    private suspend fun readAuthenticatedSettledOriginalEvidence(
        operationId: OperationId,
        expectedEpoch: Long,
        expectedSequence: Long,
        expectedJournalHash: PayloadDigest,
    ): RetainedCommandEvidence? {
        val opPhysical = frame.io.readPhysicalRow(
            RuntimeHistoryTableV2.OPERATION,
            "rowid",
            " FROM main.operation_result WHERE scope=? AND operationId=?",
            listOf(frame.scopeKey, operationId.value),
        )
        val op = try { RuntimeHistoryRowViewV2(opPhysical).operation() } finally { opPhysical.clear() }
        try {
            if (op.epoch != expectedEpoch || op.sequence != expectedSequence) return null
            val journalPhysical = frame.io.readPhysicalRow(
                RuntimeHistoryTableV2.JOURNAL,
                "rowid",
                " FROM main.journal_envelope WHERE scope=? AND epoch=? AND sequence=?",
                listOf(frame.scopeKey, expectedEpoch, expectedSequence),
            )
            val journal = try { RuntimeHistoryRowViewV2(journalPhysical).journal() } finally { journalPhysical.clear() }
            try {
                if (journal.operationId != operationId.value || journal.hash != expectedJournalHash.value) return null
                return decodeRetainedCommand(frame.coordinates.scope, operationId, op, journal)
            } finally {
                journal.envelope.fill(0)
            }
        } finally {
            op.result.fill(0)
        }
    }

    private suspend fun authenticateSettledEventForAncestry(
        sequence: Long,
        parent: NativeHistoryRecordedHeadV2,
        root: RuntimeStateTreeRootV1,
        nodes: RoomRuntimeHistoryStateNodes,
    ): RuntimeHistorySelectedEventV2? {
        if (sequence !in 1L..parent.historySequence) return null
        val digest = if (sequence == parent.historySequence) parent.historyDigest else {
            val anchored = nodes.readPoint(root, RuntimeHistoryStateValues.eventKey(sequence))
                as? RuntimeStateTreePointResultV1.Present ?: return null
            PayloadDigest(historyUtf8V2(anchored.entry.unsafeValue()))
        }
        val record = frame.native.original.record
        val attempt = record.attempt?.facts ?: return null
        val physical = frame.io.readPhysicalRow(
            RuntimeHistoryTableV2.EVENT,
            "rowid",
            " FROM main.runtime_history_event_v2 WHERE sequence=?",
            listOf(sequence),
        )
        try {
            val event = RuntimeHistoryRowViewV2(physical).event()
            try {
                val header = event.checkedHeader()
                RuntimeHistoryCodecV2.authenticateCheckpointEvent(event, digest, header)
                if (header.sequence != sequence || header.scope != frame.scopeKey ||
                    header.storageId != frame.coordinates.storageInstanceId ||
                    header.bindingDigest != record.allocation.originalNativeBindingDigest ||
                    header.originalAllocationDigest != record.allocation.digest ||
                    header.definitionDigest != record.definition?.definitionDigest ||
                    header.installationAttemptId != attempt.issuedAttemptId ||
                    header.installationAttemptSequence != attempt.attemptSequence ||
                    header.assignmentId != frame.coordinates.assignmentId ||
                    header.installationGenesisDigest != parent.installationGenesisDigest) return null
                return RuntimeHistorySelectedEventV2(header, digest, event.encodedBytes)
            } finally {
                event.header.fill(0)
            }
        } finally {
            physical.clear()
        }
    }
}
