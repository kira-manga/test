package com.ukkera.pos.database

import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.MonotonicMoment
import com.ukkera.pos.security.NativeHistoryOriginalIntentV2
import com.ukkera.pos.security.NativeHistoryOriginalResourceV2
import com.ukkera.pos.security.NativeHistoryResourceKindV2
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.PrincipalKind
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SelfOwnedNativeHistoryWireV2
import com.ukkera.pos.security.SessionGeneration
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.flow.MutableStateFlow

private val databaseCodecsWarmed = MutableStateFlow(false)

internal expect fun warmPlatformCheckoutCrypto()

/**
 * Pure in-memory JVM warmup run once per process on operational open. Exercises SHA-256,
 * JCA AES-GCM/HMAC, native history intent wire encoding, and command-authorization evidence
 * codec encoding/decoding on synthetic throwaway values with zero DB/file IO and zero retained
 * state or authority.
 */
internal fun warmDatabaseRuntimeCodecs() {
    if (!databaseCodecsWarmed.compareAndSet(false, true)) return
    warmPlatformCheckoutCrypto()
    val sample = ByteArray(64) { it.toByte() }
    val id1 = DomainId("019ad62c-d830-7000-8000-000000000401")
    val id2 = DomainId("019ad62c-d830-7000-8000-000000000402")
    val id3 = DomainId("019ad62c-d830-7000-8000-000000000403")
    val id4 = DomainId("019ad62c-d830-7000-8000-000000000404")
    val op1 = OperationId(id1.value)
    val scope = BranchScope(id1, id2, id3)
    val digest = PayloadDigest("a".repeat(64))
    val intent = NativeHistoryOriginalIntentV2(
        purposeTag = 2,
        originalRequestId = id1,
        originalRequestDigest = digest,
        originalOperationId = id1,
        originalActorId = id4,
        dependenciesDigest = digest,
        originalFactsDigest = digest,
        resources = listOf(
            NativeHistoryOriginalResourceV2(3, NativeHistoryResourceKindV2.ORDER_CUSTODY, id4, false, digest),
        ),
    )
    val evidence = RuntimeCommandAuthorizationEvidenceV1(
        purposeTag = RuntimeWritePurposeV2.COMMAND_APPLY.tag,
        operationId = op1,
        commandName = "sales.collection.stock",
        commandVersion = 2,
        semanticDigest = digest,
        requirement = RuntimeCommandRequirementV1(
            action = SecurityAction.ORDER_CREATE,
            verb = PermissionVerb.PERFORM,
            scope = scope,
            documentId = id4,
            documentRevision = Revision(0),
            payloadDigest = digest,
            operationId = op1,
            reasonCode = "order.create",
            limitKind = "none",
            amount = null,
            baseAmount = null,
            ownerId = null,
        ),
        authorization = RuntimeCommandAuthorizationSnapshotV1(
            scope = scope,
            actorId = id4,
            sessionId = id2,
            deviceId = id3,
            generation = SessionGeneration(1),
            principalKind = PrincipalKind.LOCAL_EMPLOYEE,
            authenticationPurpose = AuthenticationPurpose.INTERACTIVE,
            accountRevision = Revision(1),
            credentialRevision = Revision(1),
            admissionRevision = Revision(1),
            policyRevision = Revision(1),
            access = RuntimeCommandAccessWindowV1(
                issuerContextId = id1,
                issuedAt = MonotonicMoment(id2, 1_000L),
                observedAt = MonotonicMoment(id2, 2_000L),
                expiresAtElapsedMillis = 60_000L,
                credentialRevisionAtIssue = Revision(1),
                admissionRevisionAtIssue = Revision(1),
            ),
            dependencies = RuntimeCommandAuthorizationDependenciesV1(digest, digest, digest, digest),
        ),
        actionApprovalId = null,
        nativeRecordDigest = digest,
        capturedChanges = 1,
    )
    val at = UtcInstant.parseCanonical("2026-08-01T08:00:00Z")
    val treeKeyA = RuntimeStateTreeKeyV1.of(byteArrayOf(0x12, 0x01, 0x34))
    val treeKeyB = RuntimeStateTreeKeyV1.of(byteArrayOf(0x12, 0x11, 0x56))
    val branchPrefix = byteArrayOf(0x12)
    val payload = StoredBytes(sample)
    val payloadHash = sha256(sample)
    val aggKey = AggregateKey("sales.order", id4)
    val claimKey = ClaimKey("sales.order.claim", id4.value)
    val producer = StreamedProducerIdentityV2(op1, StockStreamingCommandsV2.COLLECTION, id4, digest)
    val journalRoot = JournalRootV2(
        identity = RetainedCommandIdentityV2(
            scope = scope,
            producer = producer,
            assignmentId = id1,
            authorityEpoch = Revision(1),
            sequence = JournalSequence(1),
            recordedAt = at,
            authenticationId = id2,
            policyRevision = Revision(1),
            resultHash = digest,
            previousJournalHash = digest,
        ),
        fragmentCount = 1L,
        streamBytes = 192L,
        commitment = digest,
        counts = longArrayOf(1L, 1L, 1L, 0L, 0L, 0L, 0L, 0L),
        sectionBytes = longArrayOf(64L, 64L, 64L, 0L, 0L, 0L, 0L, 0L),
    )
    val sampleFrames: List<RetainedCommandFrameV2> = listOf(
        RetainedCommandFrameV2.Normalized(payload),
        RetainedCommandFrameV2.Result(payload),
        RetainedCommandFrameV2.Write(RetainedAggregateWrite(aggKey, Revision(1), "sales.order/v1", payload, payloadHash)),
        RetainedCommandFrameV2.Claim(RetainedClaimChange(RetainedClaimAction.ACQUIRE, claimKey, id4)),
        RetainedCommandFrameV2.Source(StreamedSourceObservationV2.Aggregate(aggKey, Revision(1), "sales.order/v1", payload, payloadHash, producer)),
        RetainedCommandFrameV2.Source(StreamedSourceObservationV2.Current(aggKey, Revision(1), "sales.order/v1", payload, payloadHash)),
        RetainedCommandFrameV2.Source(StreamedSourceObservationV2.Claim(claimKey, id4)),
        RetainedCommandFrameV2.Effect(StreamedEffectV2("sales.order.effect", id4, payload)),
        RetainedCommandFrameV2.Resource(RecoveryResourceKey(RecoveryResourceKind.ORDER_CUSTODY, id4)),
    )
    repeat(256) {
        sha256(sample)
        SelfOwnedNativeHistoryWireV2.decodeIntent(SelfOwnedNativeHistoryWireV2.encodeIntent(intent))
        RuntimeCommandAuthorizationEvidenceCodec.decode(RuntimeCommandAuthorizationEvidenceCodec.encode(evidence))
    }
    repeat(256) {
        val leafA = RuntimeStateTreeCodecV1.encodeLeaf(treeKeyA, sample)
        val leafB = RuntimeStateTreeCodecV1.encodeLeaf(treeKeyB, sample)
        val slots = arrayOfNulls<RuntimeStateTreeNodeRefV1>(16)
        slots[0] = leafA.ref()
        slots[1] = leafB.ref()
        val branch = RuntimeStateTreeCodecV1.encodeBranch(branchPrefix, 2, slots)
        RuntimeStateTreeCodecV1.decodeAndVerify(leafA.ref(), leafA.copyBytes())
        RuntimeStateTreeCodecV1.decodeAndVerify(branch.ref(), branch.copyBytes())
        RetainedCommandFramesV2.decodeRoot(RetainedCommandFramesV2.encodeRoot(journalRoot))
        for (frame in sampleFrames) {
            RetainedCommandFramesV2.decode(RetainedCommandFramesV2.encode(frame))
        }
    }
}
