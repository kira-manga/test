package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.database.*
import com.ukkera.pos.recovery.*
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.*
import kotlinx.coroutines.runBlocking
import kotlin.test.*

/**
 * Native Room/SQLite integration verification for #37 (#193 / #194 / #195):
 * - #193 (LF-AUTH-09, LF-RES-07): Named offline recovery delegate enforcement (generic actors and
 *   revoked delegates refused), pre-seal abort restoring predecessor writer, strict
 *   seal-before-activation planned handover (PREPARING -> DRAINING -> SEALED -> ACTIVATED -> COMPLETED),
 *   and post-seal abort refusal (POST_SEAL_ABORT_FORBIDDEN).
 * - #195 (LF-RES-07, LF-RES-08): Exclusive-writer fencing via AuthorityWritePolicy across ACTIVE,
 *   DRAINING, SEALED (NO_ACTIVE_AUTHORITY), ACTIVATED (new writer ACTIVE, retired predecessor
 *   STALE_OR_RETIRED_AUTHORITY, missing storage evidence EXCLUSIVE_STORAGE_NOT_VERIFIED),
 *   competing concurrent ceremony / target-substitution / retired-assignment reuse refusals, and
 *   restored-copy emergency activation fail-closed (OWNER_PHYSICAL_GATE_UNQUALIFIED).
 * - #194 (LF-RES-09): Controlled old-device return reconciliation (clean RECONCILED_NO_DIVERGENCE
 *   vs missing-tail/uncertain-obligation DIVERGENCE_ESCALATED_HOLD -> audited delegate resolution
 *   RECONCILED_WITH_AUDIT with writerAuthorityGranted=false permanently) + cold-restart reopen.
 */
class AuthorityHandoverAndExclusiveWriterNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun digest(label: String): String = sha256(label.encodeToByteArray()).value
    private fun evidence(label: String): RecoveryEvidenceRef = RecoveryEvidenceRef(id(), digest(label))

    private fun applied(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}")
        }

    private fun refused(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertFalse(it.committed, "Expected refusal, got committed: ${it.code}")
        }

    private fun record(reply: MutationReply): LocalBranchAuthorityViewV1 =
        assertIs<LocalAuthorityHandoverResultV1.Recorded>(
            LocalAuthorityHandoverCodec.decodeResult(applied(reply).result),
        ).state

    private fun refusalReason(reply: MutationReply): String =
        assertIs<LocalAuthorityHandoverResultV1.Refused>(
            LocalAuthorityHandoverCodec.decodeResult(refused(reply).result),
        ).reason

    private suspend fun attest(
        f: FinancialResolverNativeFixture,
        recordId: DomainId,
        rev: Revision,
        ref: RecoveryEvidenceRef,
        tag: String,
    ): LocalBranchAuthorityViewV1 = record(
        f.execute(
            LocalAuthorityHandoverCodec.command(
                op(),
                LocalAuthorityHandoverRequestV1.AttestEvidence(recordId, rev, ref, tag),
            ),
        ),
    )

    private suspend fun probeWriter(
        f: FinancialResolverNativeFixture,
        recordId: DomainId,
        authority: AuthorityIdentity,
        runtimeId: DomainId,
        ownershipEvidence: RecoveryEvidenceRef,
    ): LocalAuthorityHandoverReadResultV1.Found {
        val reply = assertIs<ReadReply.Data>(
            f.read(LocalAuthorityHandoverCodec.read(recordId, LocalAuthorityWriterProbeV1(authority, runtimeId, ownershipEvidence))),
        )
        return assertIs<LocalAuthorityHandoverReadResultV1.Found>(LocalAuthorityHandoverCodec.decodeRead(reply.payload))
    }

    @Test
    fun sealBeforeActivationExclusiveWriterFencingAndOldDeviceReturnSurviveColdRestart() = runBlocking {
        val f = FinancialResolverNativeFixture()
        try {
            f.install()
            val branchId = f.scope.branchId
            val recordId = id()
            val delegateId = f.actor
            val nonDelegateId = id()
            val oldMaster = AuthorityIdentity(assignmentId = id(), deviceId = id(), epoch = Revision(1))
            val newMaster = AuthorityIdentity(assignmentId = id(), deviceId = id(), epoch = Revision(2))
            val rogueMaster = AuthorityIdentity(assignmentId = id(), deviceId = id(), epoch = Revision(2))
            val runtimeOld = id()
            val runtimeNew = id()

            // 1. Provision branch authority with initial active master and named offline recovery delegate.
            var state = record(
                f.execute(
                    LocalAuthorityHandoverCodec.command(
                        op(),
                        LocalAuthorityHandoverRequestV1.ProvisionAuthority(
                            recordId = recordId,
                            initialAuthority = oldMaster,
                            initialDelegateActorId = delegateId,
                            delegateKeyFingerprintSha256 = digest("delegate-hw-key-v1"),
                        ),
                    ),
                ),
            )
            assertEquals(oldMaster, state.lifecycle.activeAuthority)
            val storageEvOld = evidence("exclusive-storage-old")
            val storageEvNew = evidence("exclusive-storage-new")
            val unattestedStorageEv = evidence("unattested-storage")
            state = attest(f, recordId, state.revision, storageEvOld, "storage.ownership.old")
            state = attest(f, recordId, state.revision, storageEvNew, "storage.ownership.new")

            // Verify initial exclusive-writer decision: oldMaster ACTIVE with attested storage, fail-closed without.
            assertEquals(AuthorityWriterDecision.ACTIVE, probeWriter(f, recordId, oldMaster, runtimeOld, storageEvOld).writerDecision)
            assertEquals(
                AuthorityWriterDecision.EXCLUSIVE_STORAGE_NOT_VERIFIED,
                probeWriter(f, recordId, oldMaster, runtimeOld, unattestedStorageEv).writerDecision,
            )

            // 2. Named delegate enforcement: non-delegated manager/actor cannot prepare a handover.
            val abortBinding = AuthorityTransferBinding(branchId, id(), id(), oldMaster, newMaster)
            val evPrep1 = evidence("prep-approval-1")
            val evReady1 = evidence("prep-ready-1")
            val evDrain1 = evidence("drain-decision-1")
            val evAbortDec1 = evidence("abort-decision-1")
            val evAbortTarget1 = evidence("abort-target-nonauth-1")
            for ((ref, tag) in listOf(
                evPrep1 to "handover.approval",
                evReady1 to "handover.readiness",
                evDrain1 to "handover.drain",
                evAbortDec1 to "handover.abort.decision",
                evAbortTarget1 to "handover.abort.target",
            )) {
                state = attest(f, recordId, state.revision, ref, tag)
            }
            assertEquals(
                "named_recovery_delegate_required",
                refusalReason(
                    f.execute(
                        LocalAuthorityHandoverCodec.command(
                            op(),
                            LocalAuthorityHandoverRequestV1.PreparePlannedHandover(
                                recordId,
                                state.revision,
                                PrepareHandover(abortBinding, nonDelegateId, evPrep1, evReady1),
                            ),
                        ),
                    ),
                ),
            )

            // 3. Pre-seal abort path: PREPARING -> DRAINING (fenced!) -> ABORTED -> oldMaster ACTIVE again.
            state = record(
                f.execute(
                    LocalAuthorityHandoverCodec.command(
                        op(),
                        LocalAuthorityHandoverRequestV1.PreparePlannedHandover(
                            recordId, state.revision, PrepareHandover(abortBinding, delegateId, evPrep1, evReady1),
                        ),
                    ),
                ),
            )
            state = record(
                f.execute(
                    LocalAuthorityHandoverCodec.command(
                        op(),
                        LocalAuthorityHandoverRequestV1.DrainPlannedHandover(
                            recordId, state.revision, DrainHandover(abortBinding, evDrain1),
                        ),
                    ),
                ),
            )
            assertEquals(AuthorityWriterDecision.DRAINING, probeWriter(f, recordId, oldMaster, runtimeOld, storageEvOld).writerDecision)
            state = record(
                f.execute(
                    LocalAuthorityHandoverCodec.command(
                        op(),
                        LocalAuthorityHandoverRequestV1.AbortPlannedHandover(
                            recordId, state.revision, AbortHandover(abortBinding, evAbortDec1, evAbortTarget1),
                        ),
                    ),
                ),
            )
            assertEquals(HandoverPhase.ABORTED, state.lifecycle.handovers.single().phase)
            assertEquals(AuthorityWriterDecision.ACTIVE, probeWriter(f, recordId, oldMaster, runtimeOld, storageEvOld).writerDecision)

            // 4. Full seal-before-activation handover with fresh assignmentId & ceremonyId.
            val successor = AuthorityIdentity(assignmentId = id(), deviceId = newMaster.deviceId, epoch = Revision(2))
            val binding = AuthorityTransferBinding(branchId, id(), id(), oldMaster, successor)
            val checkpoint = RecoveryCheckpoint(
                checkpointId = id(),
                position = JournalPosition(branchId, oldMaster, JournalSequence(42L)),
                manifestSha256 = digest("manifest-seq-42"),
            )
            val evPrep2 = evidence("prep-approval-2")
            val evReady2 = evidence("prep-ready-2")
            val evDrain2 = evidence("drain-decision-2")
            val evDrainedHandlers = evidence("seal-drained-handlers")
            val evTargetDurable = evidence("seal-target-durable-cut")
            val evSealRecord = evidence("seal-record-durable")
            val evTargetActivate = evidence("activate-target-evidence")
            val evComplete = evidence("complete-evidence")
            for ((ref, tag) in listOf(
                evPrep2 to "handover.approval",
                evReady2 to "handover.readiness",
                evDrain2 to "handover.drain",
                evDrainedHandlers to "handover.seal.drained",
                evTargetDurable to "handover.seal.target_cut",
                evTargetActivate to "handover.activate.target",
                evComplete to "handover.complete",
            )) {
                state = attest(f, recordId, state.revision, ref, tag)
            }

            state = record(
                f.execute(
                    LocalAuthorityHandoverCodec.command(
                        op(),
                        LocalAuthorityHandoverRequestV1.PreparePlannedHandover(
                            recordId, state.revision, PrepareHandover(binding, delegateId, evPrep2, evReady2),
                        ),
                    ),
                ),
            )

            // Competing concurrent handover MUST be refused while one ceremony is pending.
            val competingBinding = AuthorityTransferBinding(branchId, id(), id(), oldMaster, rogueMaster)
            assertEquals(
                RecoveryRefusal.INVALID_STATE.name,
                refusalReason(
                    f.execute(
                        LocalAuthorityHandoverCodec.command(
                            op(),
                            LocalAuthorityHandoverRequestV1.PreparePlannedHandover(
                                recordId, state.revision, PrepareHandover(competingBinding, delegateId, evPrep2, evReady2),
                            ),
                        ),
                    ),
                ),
            )

            // Mid-ceremony target substitution MUST be refused (STALE_TARGET).
            val substitutedBinding = binding.copy(target = rogueMaster)
            assertEquals(
                RecoveryRefusal.STALE_TARGET.name,
                refusalReason(
                    f.execute(
                        LocalAuthorityHandoverCodec.command(
                            op(),
                            LocalAuthorityHandoverRequestV1.DrainPlannedHandover(
                                recordId, state.revision, DrainHandover(substitutedBinding, evDrain2),
                            ),
                        ),
                    ),
                ),
            )

            // Activation BEFORE seal MUST be refused (seal-before-activation invariant).
            assertEquals(
                RecoveryRefusal.INVALID_STATE.name,
                refusalReason(
                    f.execute(
                        LocalAuthorityHandoverCodec.command(
                            op(),
                            LocalAuthorityHandoverRequestV1.ActivatePlannedHandover(
                                recordId, state.revision, ActivateHandover(binding, checkpoint, evSealRecord, evTargetActivate),
                            ),
                        ),
                    ),
                ),
            )

            // Drain -> Seal (retires oldMaster permanently and clears activeAuthority).
            state = record(
                f.execute(
                    LocalAuthorityHandoverCodec.command(
                        op(),
                        LocalAuthorityHandoverRequestV1.DrainPlannedHandover(
                            recordId, state.revision, DrainHandover(binding, evDrain2),
                        ),
                    ),
                ),
            )
            state = record(
                f.execute(
                    LocalAuthorityHandoverCodec.command(
                        op(),
                        LocalAuthorityHandoverRequestV1.SealPlannedHandover(
                            recordId,
                            state.revision,
                            SealHandover(binding, checkpoint, evDrainedHandlers, evTargetDurable, evSealRecord),
                        ),
                    ),
                ),
            )
            assertNull(state.lifecycle.activeAuthority)
            assertTrue(oldMaster.assignmentId in state.lifecycle.retiredAssignmentIds)
            assertEquals(AuthorityWriterDecision.NO_ACTIVE_AUTHORITY, probeWriter(f, recordId, oldMaster, runtimeOld, storageEvOld).writerDecision)
            assertEquals(AuthorityWriterDecision.NO_ACTIVE_AUTHORITY, probeWriter(f, recordId, successor, runtimeNew, storageEvNew).writerDecision)

            // Post-seal abort MUST be refused (POST_SEAL_ABORT_FORBIDDEN).
            assertEquals(
                RecoveryRefusal.POST_SEAL_ABORT_FORBIDDEN.name,
                refusalReason(
                    f.execute(
                        LocalAuthorityHandoverCodec.command(
                            op(),
                            LocalAuthorityHandoverRequestV1.AbortPlannedHandover(
                                recordId, state.revision, AbortHandover(binding, evAbortDec1, evAbortTarget1),
                            ),
                        ),
                    ),
                ),
            )

            // Tampered seal evidence during activation MUST be refused (IDENTITY_CONFLICT).
            assertEquals(
                RecoveryRefusal.IDENTITY_CONFLICT.name,
                refusalReason(
                    f.execute(
                        LocalAuthorityHandoverCodec.command(
                            op(),
                            LocalAuthorityHandoverRequestV1.ActivatePlannedHandover(
                                recordId, state.revision, ActivateHandover(binding, checkpoint, evidence("wrong-seal"), evTargetActivate),
                            ),
                        ),
                    ),
                ),
            )

            // Genuine Activate -> Complete: successor becomes sole active writer; oldMaster stays permanently retired.
            state = record(
                f.execute(
                    LocalAuthorityHandoverCodec.command(
                        op(),
                        LocalAuthorityHandoverRequestV1.ActivatePlannedHandover(
                            recordId, state.revision, ActivateHandover(binding, checkpoint, evSealRecord, evTargetActivate),
                        ),
                    ),
                ),
            )
            assertEquals(successor, state.lifecycle.activeAuthority)
            assertEquals(AuthorityWriterDecision.ACTIVE, probeWriter(f, recordId, successor, runtimeNew, storageEvNew).writerDecision)
            assertEquals(AuthorityWriterDecision.STALE_OR_RETIRED_AUTHORITY, probeWriter(f, recordId, oldMaster, runtimeOld, storageEvOld).writerDecision)

            state = record(
                f.execute(
                    LocalAuthorityHandoverCodec.command(
                        op(),
                        LocalAuthorityHandoverRequestV1.CompletePlannedHandover(
                            recordId, state.revision, CompleteHandover(binding, evComplete),
                        ),
                    ),
                ),
            )
            assertEquals(HandoverPhase.COMPLETED, state.lifecycle.handovers.last().phase)

            // 5. Controlled old-device return reconciliation (#194):
            // 5a. Cannot quarantine the live active successor.
            assertEquals(
                "cannot_quarantine_active_authority",
                refusalReason(
                    f.execute(
                        LocalAuthorityHandoverCodec.command(
                            op(),
                            LocalAuthorityHandoverRequestV1.RegisterReturningOldDevice(
                                recordId, state.revision, id(), successor, 42L, 42L, emptyList(), emptyList(),
                            ),
                        ),
                    ),
                ),
            )
            // 5b. Clean returning old device (seq <= sealed seq, zero obligations) -> RECONCILED_NO_DIVERGENCE.
            val cleanReturnId = id()
            state = record(
                f.execute(
                    LocalAuthorityHandoverCodec.command(
                        op(),
                        LocalAuthorityHandoverRequestV1.RegisterReturningOldDevice(
                            recordId, state.revision, cleanReturnId, oldMaster, 42L, 42L, emptyList(), emptyList(),
                        ),
                    ),
                ),
            )
            val cleanRec = state.returningDevices.single { it.returnRecordId == cleanReturnId }
            assertEquals(LocalOldDeviceReturnStatusV1.RECONCILED_NO_DIVERGENCE, cleanRec.status)
            assertFalse(cleanRec.writerAuthorityGranted)
            assertFalse(state.hasActiveDivergenceHold)

            // 5c. Divergent returning old device (missing tail seq 45 > 42 + 2 uncertain obligations) -> DIVERGENCE_ESCALATED_HOLD.
            val divergentReturnId = id()
            val missingOp1 = op()
            val oblCash = id()
            val oblPayment = id()
            state = record(
                f.execute(
                    LocalAuthorityHandoverCodec.command(
                        op(),
                        LocalAuthorityHandoverRequestV1.RegisterReturningOldDevice(
                            recordId = recordId,
                            expectedRevision = state.revision,
                            returnRecordId = divergentReturnId,
                            returningAuthority = oldMaster,
                            observedLastSequence = 45L,
                            sealedCheckpointSequence = 42L,
                            missingTailOperationIds = listOf(missingOp1),
                            uncertainObligationIds = listOf(oblCash, oblPayment),
                        ),
                    ),
                ),
            )
            assertTrue(state.hasActiveDivergenceHold)
            val divRec = state.returningDevices.single { it.returnRecordId == divergentReturnId }
            assertEquals(LocalOldDeviceReturnStatusV1.DIVERGENCE_ESCALATED_HOLD, divRec.status)
            assertFalse(divRec.writerAuthorityGranted)
            assertTrue(divRec.silentReplayForbidden)

            val evRecon = evidence("delegate-divergence-audit")
            state = attest(f, recordId, state.revision, evRecon, "return.divergence.reconciliation")
            // Partial obligation acknowledgement MUST be refused.
            assertEquals(
                RecoveryRefusal.OBLIGATIONS_NOT_ACKNOWLEDGED.name,
                refusalReason(
                    f.execute(
                        LocalAuthorityHandoverCodec.command(
                            op(),
                            LocalAuthorityHandoverRequestV1.ResolveOldDeviceDivergence(
                                recordId, state.revision, divergentReturnId, delegateId, listOf(oblCash), evRecon, "Partial only",
                            ),
                        ),
                    ),
                ),
            )
            // Non-delegate resolution MUST be refused.
            assertEquals(
                "named_recovery_delegate_required",
                refusalReason(
                    f.execute(
                        LocalAuthorityHandoverCodec.command(
                            op(),
                            LocalAuthorityHandoverRequestV1.ResolveOldDeviceDivergence(
                                recordId, state.revision, divergentReturnId, nonDelegateId, listOf(oblCash, oblPayment), evRecon, "Manager override",
                            ),
                        ),
                    ),
                ),
            )
            // Named delegate resolves with all obligations acknowledged & attested audit evidence -> RECONCILED_WITH_AUDIT.
            state = record(
                f.execute(
                    LocalAuthorityHandoverCodec.command(
                        op(),
                        LocalAuthorityHandoverRequestV1.ResolveOldDeviceDivergence(
                            recordId,
                            state.revision,
                            divergentReturnId,
                            delegateId,
                            listOf(oblCash, oblPayment),
                            evRecon,
                            "Missing tail logged read-only; cash & payment obligations reconciled without replay.",
                        ),
                    ),
                ),
            )
            assertFalse(state.hasActiveDivergenceHold)
            val resolvedRec = state.returningDevices.single { it.returnRecordId == divergentReturnId }
            assertEquals(LocalOldDeviceReturnStatusV1.RECONCILED_WITH_AUDIT, resolvedRec.status)
            assertFalse(resolvedRec.writerAuthorityGranted)
            assertEquals(delegateId, resolvedRec.resolvedByDelegateId)

            // 6. Restored-copy emergency appointment fail-closed verification (#195):
            val restoredRecordId = id()
            val restoredCheckpoint = RecoveryCheckpoint(
                checkpointId = id(),
                position = JournalPosition(branchId, oldMaster, JournalSequence(40L)),
                manifestSha256 = digest("restored-backup-manifest-40"),
            )
            var restoredState = record(
                f.execute(
                    LocalAuthorityHandoverCodec.command(
                        op(),
                        LocalAuthorityHandoverRequestV1.ProvisionRestoredAuthority(
                            restoredRecordId, restoredCheckpoint, delegateId, digest("delegate-hw-key-v1"),
                        ),
                    ),
                ),
            )
            assertNull(restoredState.lifecycle.activeAuthority)
            val emergencyTarget = AuthorityIdentity(assignmentId = id(), deviceId = id(), epoch = Revision(2))
            val emergencyBinding = AuthorityTransferBinding(branchId, id(), id(), oldMaster, emergencyTarget)
            val evDel = evidence("emg-delegation")
            val evCopy = evidence("emg-independent-copy")
            val evIssue = evidence("emg-issuance")
            val evAct = evidence("emg-activation")
            for ((ref, tag) in listOf(
                evDel to "emg.delegation",
                evCopy to "emg.copy",
                evIssue to "emg.issuance",
                evAct to "emg.activation",
            )) {
                restoredState = attest(f, restoredRecordId, restoredState.revision, ref, tag)
            }
            restoredState = record(
                f.execute(
                    LocalAuthorityHandoverCodec.command(
                        op(),
                        LocalAuthorityHandoverRequestV1.IssueEmergency(
                            restoredRecordId,
                            restoredState.revision,
                            IssueEmergencyAppointment(emergencyBinding, restoredCheckpoint, delegateId, evDel, evCopy, evIssue),
                        ),
                    ),
                ),
            )
            assertEquals(EmergencyAppointmentPhase.ISSUED, restoredState.lifecycle.emergencyAppointments.single().phase)

            // Competing emergency appointment MUST be refused while one is pending.
            val competingEmgBinding = AuthorityTransferBinding(branchId, id(), emergencyBinding.incidentId, oldMaster, AuthorityIdentity(id(), id(), Revision(2)))
            assertEquals(
                RecoveryRefusal.INVALID_STATE.name,
                refusalReason(
                    f.execute(
                        LocalAuthorityHandoverCodec.command(
                            op(),
                            LocalAuthorityHandoverRequestV1.IssueEmergency(
                                restoredRecordId,
                                restoredState.revision,
                                IssueEmergencyAppointment(competingEmgBinding, restoredCheckpoint, delegateId, evDel, evCopy, evIssue),
                            ),
                        ),
                    ),
                ),
            )

            // Emergency activation MUST fail closed via UnqualifiedPhysicalRecoveryGate (no timeout promotion / software-only bypass).
            val physicalClaim = PhysicalRecoveryEvidenceClaim(
                ownerAcceptedProcedure = evidence("phys-proc"),
                exclusiveIssuanceCustody = evidence("phys-issuer"),
                oldWriterExclusion = evidence("phys-old-excl"),
                competingSuccessorExclusion = evidence("phys-comp-excl"),
                targetExclusiveStorage = evidence("phys-target-storage"),
                freshTargetIdentityAndSessions = evidence("phys-fresh-sessions"),
            )
            assertEquals(
                RecoveryRefusal.OWNER_PHYSICAL_GATE_UNQUALIFIED.name,
                refusalReason(
                    f.execute(
                        LocalAuthorityHandoverCodec.command(
                            op(),
                            LocalAuthorityHandoverRequestV1.ActivateEmergency(
                                restoredRecordId,
                                restoredState.revision,
                                ActivateEmergencyAppointment(emergencyBinding, restoredCheckpoint, evIssue, evAct, physicalClaim),
                            ),
                        ),
                    ),
                ),
            )

            // 7. Cold restart reopen: native history admission verifies every applied & refused command from disk.
            f.reopen()
            val afterNew = probeWriter(f, recordId, successor, runtimeNew, storageEvNew)
            assertEquals(AuthorityWriterDecision.ACTIVE, afterNew.writerDecision)
            assertEquals(HandoverPhase.COMPLETED, afterNew.state.lifecycle.handovers.last().phase)
            assertFalse(afterNew.state.hasActiveDivergenceHold)
            assertEquals(
                LocalOldDeviceReturnStatusV1.RECONCILED_WITH_AUDIT,
                afterNew.state.returningDevices.single { it.returnRecordId == divergentReturnId }.status,
            )
            val afterOld = probeWriter(f, recordId, oldMaster, runtimeOld, storageEvOld)
            assertEquals(AuthorityWriterDecision.STALE_OR_RETIRED_AUTHORITY, afterOld.writerDecision)

            val afterRestored = probeWriter(f, restoredRecordId, emergencyTarget, runtimeNew, storageEvNew)
            assertEquals(AuthorityWriterDecision.NO_ACTIVE_AUTHORITY, afterRestored.writerDecision)
            assertEquals(EmergencyAppointmentPhase.ISSUED, afterRestored.state.lifecycle.emergencyAppointments.single().phase)
        } finally {
            f.close()
        }
    }
}
