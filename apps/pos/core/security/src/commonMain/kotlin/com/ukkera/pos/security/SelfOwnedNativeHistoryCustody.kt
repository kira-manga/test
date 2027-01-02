package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.UtcInstant
import kotlin.coroutines.CoroutineContext

/**
 * A single affine claim on the original P2 lifetime. There is no public constructor, injected
 * controller, clock, path, SQL handle, verifier or close callback. Public visibility exists
 * only for the downstream database module; this capability must not enter UI/RPC containers.
 * A native record is authenticated data, not a complete-history or writer grant.
 */
public class SelfOwnedNativeHistoryCustody internal constructor(
    internal val controller: SelfOwnedNativeHistoryController,
) {
    public val compositionProfile: LocalCompositionSdkProfileV1 get() = controller.compositionProfile
    /** Fresh binding DATA through this actual transferred owner; never a history/writer grant. */
    public suspend fun readOwnedOriginalNativeBinding(): SelfOwnedNativeReadResult =
        controller.readOwnedOriginalNativeBinding()
    /**
     * Windows/macOS (V2) counterpart of [readOwnedOriginalNativeBinding]: fresh retained V2 binding
     * DATA through this actual transferred owner. Android keeps its V1 read and is refused here.
     */
    public suspend fun readOwnedOriginalNativeBindingV2(): SelfOwnedNativeReadResultV2 =
        controller.readOwnedOriginalNativeBindingV2()
    public suspend fun snapshotOriginal(): OriginalNativeHistorySnapshot = controller.snapshotOriginal()
    public suspend fun openOriginalReadOnly(): SelfOwnedNativeHistoryReadSession = controller.openOriginalReadOnly()

    /** Opens a separate bounded settled-checkpoint read session over the pinned original
     * database. Pending/unacknowledged/unresolved records remain on [openOriginalReadOnly].
     * Closing produces separately named read-close evidence and grants no RUN admission. */
    public suspend fun openSettledCheckpointReadOnly(): SelfOwnedNativeHistoryCheckpointReadSession =
        controller.openSettledCheckpointReadOnly()

    /** Register independent DATA with this lifetime, bound to its actually open original read. */
    public suspend fun openReceiptMembershipData(
        session: SelfOwnedNativeHistoryReadSession,
    ): SelfOwnedNativeReceiptMembershipData = controller.openReceiptMembershipData(session)

    /** Reopen only the exact parked DATA candidate after the actual read-close reobservation. */
    public suspend fun prepareReceiptMembershipDataAfterClosedRead(
        afterClose: OriginalNativeHistorySnapshot,
        data: SelfOwnedNativeReceiptMembershipData,
    ): Unit = controller.prepareReceiptMembershipDataAfterClosedRead(afterClose, data)

    /**
     * The actual installation COMMITTED settlement selects this empty resource, not a caller
     * fate/empty Boolean. The concrete installation owner must separately prove its full empty
     * installation before using an empty common DATA root; creation itself proves no history.
     */
    public suspend fun openEmptyReceiptMembershipDataAfterCommittedInstallation(
        settlement: SelfOwnedNativeRoomSettlement,
    ): SelfOwnedNativeReceiptMembershipData = controller.openEmptyReceiptMembershipDataAfterCommittedInstallation(settlement)

    /** Consumes an acknowledgement created AFTER this exact session's actual watched close. */
    public suspend fun reobserveAfterActualClose(
        close: SelfOwnedNativeHistoryReadClosed,
    ): OriginalNativeHistorySnapshot = controller.reobserveAfterActualClose(close)

    /** Consumes separately named read-close evidence from a bounded settled-checkpoint read,
     * reobserving the closed original file and every external ledger (or proved absence).
     * Never populates exhaustive delivery or admits Room/RUN. */
    public suspend fun reobserveCheckpointReadAfterActualClose(
        close: SelfOwnedNativeHistoryCheckpointReadClosed,
    ): OriginalNativeHistorySnapshot = controller.reobserveCheckpointReadAfterActualClose(close)

    /** Consumes separately named read-close evidence from a bounded settled-checkpoint read,
     * reobserving the closed original file and every external ledger (or proved absence) and
     * minting a separately owned one-shot checkpoint delivery token. Never populates exhaustive
     * delivery or grants [admitOriginalRoomAfterClosedRead]. */
    public suspend fun reobserveCheckpointReadForAdmissionAfterActualClose(
        close: SelfOwnedNativeHistoryCheckpointReadClosed,
    ): SelfOwnedNativeCheckpointReadDelivery = controller.reobserveCheckpointReadForAdmissionAfterActualClose(close)

    /** One-shot non-IO invalidation of an unconsumed checkpoint delivery token on failure/cancel. */
    public fun abandonCheckpointReadDelivery(
        delivery: SelfOwnedNativeCheckpointReadDelivery,
    ): Unit = controller.abandonCheckpointReadDelivery(delivery)

    /**
     * One-shot final publication cut for the exact post-close observation, serialized against
     * this P2 lifetime's denial. Performs no SQL/file/key/provider IO and grants no writer or
     * completion capability. Snapshot equality alone cannot supply this exact owned object.
     */
    public fun completeOriginalReadDelivery(afterClose: OriginalNativeHistorySnapshot): Unit =
        controller.completeOriginalReadDelivery(afterClose)

    /** Rejects a caller inheriting an actual original Room invocation. This is a
     * context precondition only: independent requests may enter while another
     * loan is active, and all subsequent native/SQL work retains its own gates. */
    public suspend fun requireUnborrowedRoomEntry(): Unit = controller.requireUnborrowedRoomEntry()

    /** Real downstream owner work, under this SAME P2 exclusion/watchdog. Not a fate callback. */
    public suspend fun <T> runRoomWork(block: suspend () -> T, discard: suspend (T) -> Unit): T =
        controller.runRoomWork(block, discard)
    /** The private original Room-open producer retains its exact database::close operation
     * ONCE, in the same watched native driver-open invocation. This is a resource operation,
     * not a data-work/verification callback or caller-provided success. Terminal close later
     * invokes it only after actual Room task drain, before native descriptor/lease release. */
    public fun retainOriginalRoomClose(databaseIdentity: Any, closeActualRoom: () -> Unit): Unit =
        controller.retainOriginalRoomClose(databaseIdentity, closeActualRoom)
    /** Drain an unregistered Room builder failure before its original raw cleanup. Native
     * registration permanently refuses this lane once an original Room close is retained;
     * that exact operation belongs solely to terminal native cleanup, not output discard.
     * Only callable inside this custody's retained Room invocation; does not claim SQL fate. */
    public suspend fun prepareActualRoomClose(): Unit = controller.prepareActualRoomClose()
    public suspend fun recoverOriginalRollbackPager(): Unit = controller.recoverOriginalRollbackPager()

    /** Bounded DATA observation of the SQL boundary after actual rollback-pager recovery.
     * This carries no settled-room admission or permission to resolve a pending result. */
    public suspend fun observePendingOrdinaryRoomSqlCut(): NativeHistoryPendingRoomSqlCut =
        controller.observePendingOrdinaryRoomSqlCut()
    /** Select the witnessed child and predecessor. State reads are limited to this watched
     * pager transaction. Returned DATA is delivered only after actual close and native reobservation. */
    public suspend fun readWitnessedPendingOrdinaryRoomChild(
        verifyState: (NativeHistoryWitnessedPendingChild, NativeHistoryWitnessedPendingStateNodes) -> Unit,
    ): NativeHistoryWitnessedPendingChild? = controller.readWitnessedPendingOrdinaryRoomChild(verifyState)

    /** Finish the exact ordinary order whose physical body is sealed by this native owner.
     * Parent-only or unsupported evidence leaves the pending record in place. Room admission
     * remains a separate operation. The two callbacks enforce the installed database profile. */
    public suspend fun settleWitnessedPendingOrdinaryRoomChild(
        verifyState: (NativeHistoryWitnessedPendingChild, NativeHistoryWitnessedPendingStateNodes) -> Unit,
        verifyClosedBody: (NativeHistoryWitnessedPendingChild) -> Unit,
    ): OriginalNativeHistorySnapshot? = controller.settleWitnessedPendingOrdinaryRoomChild(verifyState, verifyClosedBody)

    /** Clears only the ordinary pending record that could not yet submit SQLite COMMIT. */
    public suspend fun abandonUnsubmittedOrdinaryRoomChild(): OriginalNativeHistorySnapshot? =
        controller.abandonUnsubmittedOrdinaryRoomChild()

    public suspend fun beginRoomFrame(): SelfOwnedNativeRoomFrame = controller.beginRoomFrame()
    /** Read-only Room frame: forbids preparing or committing any Room child and skips write-only publication capture. */
    public suspend fun beginReadOnlyRoomFrame(): SelfOwnedNativeRoomFrame = controller.beginReadOnlyRoomFrame()
    /**
     * Consistent full-state backup copy of the bound original database into the new private file
     * [destinationPath], taken by the native owner itself between Room frames (only inside this
     * custody's retained Room invocation, serialized with writers). Returns the native history
     * anchor observed unchanged at that same cut. DATA only: never a writer, restore or admission.
     */
    public suspend fun captureBackupSnapshot(destinationPath: String): SelfOwnedNativeBackupCapture =
        controller.captureBackupSnapshot(destinationPath)
    /** Reservation selection only, before native attach/BEGIN. It grants no approval and
     * cannot be added to an already submitted frame or used for another operation. */
    public suspend fun beginApprovedCommandRoomFrame(operationId: DomainId): SelfOwnedNativeRoomFrame =
        controller.beginApprovedCommandRoomFrame(operationId)
    public suspend fun prepareRoomChild(frame: SelfOwnedNativeRoomFrame, child: NativeHistoryRecordedHeadV2,
        intent: NativeHistoryOriginalIntentV2, installation: SelfOwnedInstallationChild? = null,
        finalDeadline: NativeHistoryFinalDeadlineDeclaration? = null,
        protectedFinal: NativeHistoryProtectedFinalDeclaration? = null,
        businessPublications: NativeCompanyBusinessPublicationObservation? = null,
        businessPublicationDependencies: ByteArray? = null,
        ordinaryCommitEvidence: NativeOrdinaryCommitEvidenceV2? = null): Unit =
        controller.prepareRoomChild(frame, child, intent, installation, finalDeadline, protectedFinal,
            businessPublications, businessPublicationDependencies, ordinaryCommitEvidence)
    /** Final denial/elapsed observation only; never IO or renewed authorization. */
    public fun finishRoomFrameNow(frame: SelfOwnedNativeRoomFrame): Unit = controller.finishRoomFrameNow(frame)
    /** Exact-frame memory capture of the ACTUAL kernel finalWall, only after the existing
     * final pure checks passed. No IO, clock sampling, renewed authorization or fate flag. */
    public fun captureRoomFinalDeadlineNow(frame: SelfOwnedNativeRoomFrame, finalWall: UtcInstant): Unit =
        controller.captureRoomFinalDeadlineNow(frame, finalWall)
    /** Called by the concrete owner only AFTER its actual outer Room loan returned normally. */
    public suspend fun settleRoomFrameAfterOuter(frame: SelfOwnedNativeRoomFrame): SelfOwnedNativeRoomSettlement =
        controller.settleRoomFrameAfterOuter(frame)
    public fun retainUnknownRoomFrame(frame: SelfOwnedNativeRoomFrame): Unit = controller.retainUnknownRoomFrame(frame)
    /** Original independently founded human DATA, read by the same native owner, not approval. */
    public suspend fun readOriginalInstallationHumanReference(): LocalInstallationHumanReferenceV2 =
        controller.readOriginalInstallationHumanReference()
    public suspend fun readOriginalCompanyAuthority(): LocalCompanyAuthorityView = controller.readOriginalCompanyAuthority()
    public suspend fun prepareOriginalInstallation(snapshot: LocalBranchInstallationSnapshotV2): LocalCompanyInstallationAction =
        controller.prepareOriginalInstallation(snapshot)
    public suspend fun approveOriginalInstallation(action: LocalCompanyInstallationAction, headLogin: String,
        headSecret: CharArray): OriginalInstallationAttempt = controller.approveOriginalInstallation(action, headLogin, headSecret)
    public suspend fun armOriginalInstallation(attempt: OriginalInstallationAttempt): Unit = controller.armOriginalInstallation(attempt)
    public suspend fun observeOriginalInstallationCommit(attempt: OriginalInstallationAttempt): LocalInstallationCommitFactsV2 =
        controller.observeOriginalInstallationCommit(attempt)
    /** Exact closed native read identity, consumed only by the concrete full-scanner startup. */
    public fun admitOriginalRoomAfterClosedRead(afterClose: OriginalNativeHistorySnapshot,
        data: SelfOwnedNativeReceiptMembershipData? = null): Unit = controller.admitOriginalRoomAfterClosedRead(afterClose, data)

    /** Consumes the exact separately owned checkpoint delivery token, admits all reobserved
     * external company ledgers, and arms one-shot native Room driver handoff for this exact
     * settled cut. Held separate from exhaustive [admitOriginalRoomAfterClosedRead]. */
    public fun admitOriginalRoomAfterSettledCheckpointRead(
        delivery: SelfOwnedNativeCheckpointReadDelivery,
    ): Unit = controller.admitOriginalRoomAfterSettledCheckpointRead(delivery)

    /** HELD internal preview only. The same exact consumed checkpoint delivery and all-ledger
     * admission as [admitOriginalRoomAfterSettledCheckpointRead], additionally requiring the
     * original RUN role intent, and arming one native Room driver in the typed cashier-preview
     * custody: ordinary business frames only; approved, employee, policy, device, serial and
     * backup native lanes refuse before effects. No caller Boolean selects this lane. */
    public fun admitOriginalRoomAfterSettledCheckpointReadForRetailCashierPreview(
        delivery: SelfOwnedNativeCheckpointReadDelivery,
    ): Unit = controller.admitOriginalRoomAfterSettledCheckpointReadForRetailCashierPreview(delivery)

    /** Operational settled-checkpoint admission for clean settled RUN stores. Consumes the exact
     * one-shot checkpoint delivery token, admits all reobserved external company ledgers,
     * requires the original RUN role intent, and arms one native Room driver with rooted business
     * reads enabled and full operational native lanes available. */
    public fun admitOriginalRoomAfterSettledCheckpointReadForOperational(
        delivery: SelfOwnedNativeCheckpointReadDelivery,
    ): Unit = controller.admitOriginalRoomAfterSettledCheckpointReadForOperational(delivery)
    /**
     * Rebind only an ALREADY native-settled original C1 completion to this retained owner,
     * after the concrete startup's full semantic scan and actual watched native read close.
     * Consumes the exact post-close cut. It neither settles pending SQL nor signs an ACK,
     * opens Room, renews approval or grants business admission. Parsed snapshot copies fail.
     */
    public suspend fun prepareOriginalAcknowledgementRecovery(afterClose: OriginalNativeHistorySnapshot): Unit =
        controller.prepareOriginalAcknowledgementRecovery(afterClose)
    /** Original first-install pending only. Forces irreversible attempt denial BEFORE the
     * concrete startup opens the original rollback pager/full reader. No new SQL is allowed. */
    public suspend fun fenceOriginalPendingInstallation(): OriginalNativeHistorySnapshot =
        controller.fenceOriginalPendingInstallation()
    /** Complete-scan DATA plus the exact actual post-close token. Native independently binds
     * it to its already retained original pending child; absence is never a rollback result.
     * A positive reconciliation retains STOP, not RUN, and grants no new installation. */
    public suspend fun settleOriginalPendingInstallation(afterClose: OriginalNativeHistorySnapshot,
        child: SelfOwnedInstallationChild): OriginalNativeHistorySnapshot =
        controller.settleOriginalPendingInstallation(afterClose, child)
    public suspend fun originalLocalPeer(): LocalAuthenticatedPeer = controller.originalLocalPeer()
    public suspend fun acknowledgeOriginalInstallation(): Unit = controller.acknowledgeOriginalInstallation()
    public suspend fun approveAdditionalBranchInstallation(
        snapshot: LocalBranchInstallationSnapshotV2,
        authorizer: AdditionalBranchInstallationAuthorizerV2,
        headLogin: String,
        headSecret: CharArray,
    ): OriginalInstallationAttempt = controller.approveAdditionalBranchInstallation(snapshot, authorizer, headLogin, headSecret)
    public suspend fun acknowledgeAdditionalBranchInstallation(
        authorizer: AdditionalBranchInstallationAuthorizerV2,
    ): Unit = controller.acknowledgeAdditionalBranchInstallation(authorizer)
    public suspend fun originalTargetPublicKeyHex(): String = controller.originalTargetPublicKeyHex()
    public suspend fun originalCompanyRootIdentity(): OriginalCompanyRootIdentityV1 = controller.originalCompanyRootIdentity()
    public suspend fun signInterBranchTransferCommit(message: ByteArray): ByteArray =
        controller.signInterBranchTransferCommit(message)
    public val runtimeSecurity: SelfOwnedRuntimeSecurity get() = controller.runtimeSecurity

    /** Denial only. It does not close a descriptor, settle SQL, release a lease or prove death. */
    public fun denyDataUse(): Unit = controller.denyDataUse()
    public suspend fun close(): Unit = controller.close()
    override fun toString(): String = "SelfOwnedNativeHistoryCustodyV1([REDACTED])"
}

public sealed interface SelfOwnedNativeHistoryClaimResult {
    public class Claimed internal constructor(public val custody: SelfOwnedNativeHistoryCustody) : SelfOwnedNativeHistoryClaimResult
    public data class Unresolved(public val reason: SelfOwnedInstallationFailureV1) : SelfOwnedNativeHistoryClaimResult
}

/** The original native cut, not a transferable authority token and not SQL completeness. */
public class OriginalNativeHistorySnapshot internal constructor(
    internal val ownerIdentity: Any,
    internal val cutIdentity: Any,
    public val lifetimeId: DomainId,
    originalBinding: SelfOwnedNativeOriginalBinding,
    public val record: NativeHistoryAnchorRecordV2,
    public val recordDigest: PayloadDigest,
    /** Exact plaintext length after authenticated canonical decoding. */
    internal val canonicalRecordBytes: Int,
) {
    public val nativeOriginalBinding: SelfOwnedNativeOriginalBinding = originalBinding

    /** Legacy Android-only projection. A native V2 binding is never represented as Android. */
    public val originalBinding: SelfOwnedNativeBindingV1
        get() = nativeOriginalBinding as? SelfOwnedNativeBindingV1
            ?: error("This original has a platform-native V2 binding")

    override fun toString(): String = "OriginalNativeHistorySnapshotV2([REDACTED])"
}

/** Bounded physical node DATA from a single native read-only snapshot. */
public class NativeHistoryInitialCheckpointNodes internal constructor(
    private val entries: List<Entry>,
) {
    internal class Entry(val digest: PayloadDigest, val location: ByteArray, val bytes: ByteArray)
    private var readable = true

    public fun read(digest: PayloadDigest, byteLength: Int, location: ByteArray): ByteArray {
        check(readable)
        val entry = entries.singleOrNull { it.digest == digest && it.location.contentEquals(location) }
        check(entry != null && entry.bytes.size == byteLength)
        return entry.bytes.copyOf()
    }

    public fun clear() {
        readable = false
        entries.forEach { entry -> entry.location.fill(0); entry.bytes.fill(0) }
    }
}

/** Physical facts from one bounded initial checkout checkpoint read. The full scan
 * and original root, row, receipt and admission verification still own acceptance. */
public class NativeHistoryInitialCheckpointRead internal constructor(
    public val settledEvent: NativeHistoryPhysicalRowV2,
    public val installationEvent: NativeHistoryPhysicalRowV2,
    public val boundary: NativeHistoryCheckpointBoundaryV1,
    public val nodes: NativeHistoryInitialCheckpointNodes?,
) {
    public fun clear() {
        settledEvent.clear()
        installationEvent.clear()
        boundary.clear()
        nodes?.clear()
    }
}

/**
 * Finite source-fixed traversal. The resource owner retains the real handle/statements even
 * if a delivered wrapper is abandoned. Schema must end before rows, and each announced row's
 * cells must be consumed sequentially. No caller may select a table/key/column/offset/pass.
 */
public class SelfOwnedNativeHistoryReadSession internal constructor(
    internal val controller: SelfOwnedNativeHistoryReadController,
    public val original: OriginalNativeHistorySnapshot,
    internal val employeeSelection: NativeEmployeeEnrollmentHistorySelection? = null,
    internal val policySelection: NativeEmployeePolicyActivationHistorySelection? = null,
    internal val businessPublicationSelection: NativeBusinessPublicationHistorySelection? = null,
    internal val deviceAdmissionSelection: NativeDeviceAdmissionHistorySelection? = null,
) {
    /** Additive source protocol only; no custody or completeness is inferred from presence. */
    public val hasEmployeeSeedTraversal: Boolean get() = employeeSelection != null
    /** Selected by this actual internal controller, never a caller/constructor flag. It
     * announces a closed additive row grammar, not authority or traversal completeness. */
    public val hasChronologicalAccountImageTraversal: Boolean get() = controller.hasChronologicalAccountImageTraversal
    /** Closed additive grammar: actual version-one protected INSERT images at their event
     * cut, including retained immutable rows. Availability grants no origin or authority. */
    public val hasChronologicalProtectedSeedTraversal: Boolean get() = controller.hasChronologicalProtectedSeedTraversal
    /** Availability only. It neither certifies a captured history nor grants admission. */
    public val hasDataWorkspace: Boolean get() = controller.hasDataWorkspace
    /** Bounded original-snapshot observation of command-event volume. Both paths
     * independently check every native version and the selected path's limits. */
    public suspend fun exceedsCommandCaptureLimits(commands: Int, versions: Int): Boolean =
        controller.exceedsCommandCaptureLimits(commands, versions)
    public val employeeEnrollments: List<NativeEmployeeEnrollmentHistorySource> get() = employeeSelection?.sources.orEmpty().toList()
    public val hasEmployeePolicyHistoryTraversal: Boolean get() = policySelection != null
    public val employeePolicyActivations: List<NativeEmployeePolicyActivationHistorySource> get() = policySelection?.sources.orEmpty().toList()
    public val hasDeviceAdmissionHistoryTraversal: Boolean get() = deviceAdmissionSelection != null
    public val deviceAdmissions: List<NativeDeviceAdmissionHistorySource> get() = deviceAdmissionSelection?.sources.orEmpty().toList()
    /** Source protocol only. Absence of this protocol cannot prove an empty original cut. */
    public val hasBusinessPublicationObservationTraversal: Boolean get() = businessPublicationSelection != null
    public val businessPublicationObservations: List<NativeCompanyBusinessPublicationHistorySource>
        get() = businessPublicationSelection?.sources.orEmpty().toList()
    public suspend fun readSchemaPage(): NativeHistorySchemaPageV2? = controller.readSchemaPage()
    public suspend fun readSchemaBatch(): List<NativeHistorySchemaPageV2> = controller.readSchemaBatch()
    /** Reads only the event row named by the settled native head, after the schema pass.
     * The row is DATA. Reading it does not complete the traversal or admit Room. */
    public suspend fun readSettledCheckpointEvent(): NativeHistoryPhysicalRowV2 = controller.readSettledCheckpointEvent()

    /** Select the native installation event by its fixed original history position. */
    public suspend fun readCheckpointInstallationEvent(): NativeHistoryPhysicalRowV2 =
        controller.readCheckpointInstallationEvent()
    /** Read the settled head, branch authority, cohost device and installation event
     * rows on the native snapshot. This verifies that the write boundary is empty
     * and opens the original installation receipt using its native storage key. */
    public suspend fun readSettledCheckpointBoundary(): NativeHistoryCheckpointBoundaryV1 =
        controller.readSettledCheckpointBoundary()

    /** Targeted auxiliary DATA. The caller must authenticate the exact node contents. */
    public suspend fun readCheckpointNode(digest: PayloadDigest, byteLength: Int, location: ByteArray): ByteArray =
        controller.readCheckpointNode(digest, byteLength, location)
    /** Complete bounded bootstrap checkpoint DATA, or null for ordinary reads. */
    public suspend fun readInitialCheckpoint(): NativeHistoryInitialCheckpointRead? =
        controller.readInitialCheckpoint()

    public suspend fun nextRowMetadata(): NativeHistoryRowMetadataV2? = controller.nextRowMetadata()
    /** Bounded native snapshot DATA. Consume every announced row/chunk in order;
     * additional chunks, if any, belong only to the last row. No acceptance proof. */
    public suspend fun readRowBatch(): List<NativeHistoryRowBatchItemV2> = controller.readRowBatch()
    public val rowBatchProfile: NativeHistoryRowBatchProfileV2 get() = controller.rowBatchProfile
    public suspend fun readCellChunk(): NativeHistoryCellChunkV2 = controller.readCellChunk()
    /** Bounded sequential DATA from the currently announced row only. This neither
     * advances to another row nor changes its metadata, grammar or close requirement. */
    public suspend fun readCellBatch(): List<NativeHistoryCellChunkV2> = controller.readCellBatch()
    /** Inert private DATA only; retains this same original session and its actual owner. */
    public suspend fun openDataWorkspace(): SelfOwnedNativeHistoryWorkspace = controller.openDataWorkspace(this)
    public suspend fun closeOriginalRead(): SelfOwnedNativeHistoryReadClosed = controller.closeOriginalRead()
    override fun toString(): String = "SelfOwnedNativeHistoryReadSessionV1([REDACTED])"
}

/** Actual pinned SQLite head after recovering the rollback pager for an ordinary
 * pending command. Neither observation supplies native final-gate or participant evidence. */
public enum class NativeHistoryPendingRoomSqlCut {
    PARENT_PRESENT,
    CHILD_PRESENT,
    /** The exact child SQL cut also retained the native writer's final submission witness. */
    CHILD_PRESENT_WITNESSED,
}

/** Fixed-cut DATA. The caller still authenticates the rows against the selected checkpoint. */
public class NativeHistoryCheckpointBoundaryV1 internal constructor(
    public val rows: List<NativeHistoryPhysicalRowV2>,
    public val installationEventPlaintextDigest: PayloadDigest,
    private val cohostAdmissionPlaintext: ByteArray,
) {
    public fun copyCohostAdmissionPlaintext(): ByteArray = cohostAdmissionPlaintext.copyOf()

    public fun clear(): Unit {
        cohostAdmissionPlaintext.fill(0)
        rows.forEach { it.clear() }
    }
}

/** Security creates this only on actual close return; neither a Boolean nor isOpen suffices. */
public class SelfOwnedNativeHistoryReadClosed internal constructor(
    internal val ownerIdentity: Any,
    internal val sessionIdentity: Any,
    internal val original: OriginalNativeHistorySnapshot,
    internal val completeTraversal: Boolean,
    internal val employeeSelection: NativeEmployeeEnrollmentHistorySelection? = null,
    internal val policySelection: NativeEmployeePolicyActivationHistorySelection? = null,
    internal val businessPublicationSelection: NativeBusinessPublicationHistorySelection? = null,
    internal val deviceAdmissionSelection: NativeDeviceAdmissionHistorySelection? = null,
) {
    internal var consumed: Boolean = false
    override fun toString(): String = "SelfOwnedNativeHistoryReadClosedV1([REDACTED])"
}

/**
 * Bounded settled-checkpoint read session over the pinned original database.
 * Exposes ONLY the fixed schema census, settled checkpoint boundary/nodes, and source-fixed
 * bounded ledger selection (employee enrollment, policy activation, device admission, and
 * business publication) at their authenticated sequences and ordinals.
 * Closing yields [SelfOwnedNativeHistoryCheckpointReadClosed] and never sets exhaustive
 * [SelfOwnedNativeHistoryReadClosed.completeTraversal] or admits Room/RUN.
 */
public class SelfOwnedNativeHistoryCheckpointReadSession internal constructor(
    internal val controller: SelfOwnedNativeHistoryReadController,
    public val original: OriginalNativeHistorySnapshot,
    internal val employeeSelection: NativeEmployeeEnrollmentHistorySelection? = null,
    internal val policySelection: NativeEmployeePolicyActivationHistorySelection? = null,
    internal val businessPublicationSelection: NativeBusinessPublicationHistorySelection? = null,
    internal val deviceAdmissionSelection: NativeDeviceAdmissionHistorySelection? = null,
) {
    public val hasEmployeeSeedTraversal: Boolean get() = employeeSelection != null
    public val employeeEnrollments: List<NativeEmployeeEnrollmentHistorySource> get() = employeeSelection?.sources.orEmpty().toList()
    public val hasEmployeePolicyHistoryTraversal: Boolean get() = policySelection != null
    public val employeePolicyActivations: List<NativeEmployeePolicyActivationHistorySource> get() = policySelection?.sources.orEmpty().toList()
    public val hasDeviceAdmissionHistoryTraversal: Boolean get() = deviceAdmissionSelection != null
    public val deviceAdmissions: List<NativeDeviceAdmissionHistorySource> get() = deviceAdmissionSelection?.sources.orEmpty().toList()
    public val hasBusinessPublicationObservationTraversal: Boolean get() = businessPublicationSelection != null
    public val businessPublicationObservations: List<NativeCompanyBusinessPublicationHistorySource>
        get() = businessPublicationSelection?.sources.orEmpty().toList()
    public val rowBatchProfile: NativeHistoryRowBatchProfileV2 get() = controller.rowBatchProfile
    public suspend fun readSchemaPage(): NativeHistorySchemaPageV2? = controller.readSchemaPage()
    public suspend fun readSettledCheckpointEvent(): NativeHistoryPhysicalRowV2 = controller.readSettledCheckpointEvent()
    public suspend fun readCheckpointInstallationEvent(): NativeHistoryPhysicalRowV2 = controller.readCheckpointInstallationEvent()
    public suspend fun readSettledCheckpointBoundary(): NativeHistoryCheckpointBoundaryV1 = controller.readSettledCheckpointBoundary()
    public suspend fun readCheckpointNode(digest: PayloadDigest, byteLength: Int, location: ByteArray): ByteArray =
        controller.readCheckpointNode(digest, byteLength, location)
    public suspend fun nextRowMetadata(): NativeHistoryRowMetadataV2? = controller.nextRowMetadata()
    public suspend fun readRowBatch(): List<NativeHistoryRowBatchItemV2> = controller.readRowBatch()
    public suspend fun readCellChunk(): NativeHistoryCellChunkV2 = controller.readCellChunk()
    public suspend fun readCellBatch(): List<NativeHistoryCellChunkV2> = controller.readCellBatch()
    public suspend fun closeCheckpointRead(): SelfOwnedNativeHistoryCheckpointReadClosed = controller.closeCheckpointRead()
    override fun toString(): String = "SelfOwnedNativeHistoryCheckpointReadSessionV1([REDACTED])"
}

/** Separately named read-close evidence created ONLY on actual watched close of a bounded
 * settled-checkpoint read. Cannot substitute for exhaustive [SelfOwnedNativeHistoryReadClosed]. */
public class SelfOwnedNativeHistoryCheckpointReadClosed internal constructor(
    internal val ownerIdentity: Any,
    internal val sessionIdentity: Any,
    internal val original: OriginalNativeHistorySnapshot,
    internal val completeBoundedSelection: Boolean,
    internal val employeeSelection: NativeEmployeeEnrollmentHistorySelection? = null,
    internal val policySelection: NativeEmployeePolicyActivationHistorySelection? = null,
    internal val businessPublicationSelection: NativeBusinessPublicationHistorySelection? = null,
    internal val deviceAdmissionSelection: NativeDeviceAdmissionHistorySelection? = null,
) {
    internal var consumed: Boolean = false
    override fun toString(): String = "SelfOwnedNativeHistoryCheckpointReadClosedV1([REDACTED])"
}

/**
 * Separately owned one-shot native delivery token minted ONLY after actual watched close of a
 * bounded settled-checkpoint read, original-file reobservation, and all four external ledger
 * reobservations. Cannot substitute for exhaustive [SelfOwnedNativeHistoryReadClosed] or
 * [SelfOwnedNativeHistoryCustody.admitOriginalRoomAfterClosedRead], and fabricates neither
 * typed completeness nor Room admission by itself.
 */
public class SelfOwnedNativeCheckpointReadDelivery internal constructor(
    internal val ownerIdentity: Any,
    internal val deliveryIdentity: Any,
    public val original: OriginalNativeHistorySnapshot,
    internal val employeeSelection: NativeEmployeeEnrollmentHistorySelection? = null,
    internal val policySelection: NativeEmployeePolicyActivationHistorySelection? = null,
    internal val businessPublicationSelection: NativeBusinessPublicationHistorySelection? = null,
    internal val deviceAdmissionSelection: NativeDeviceAdmissionHistorySelection? = null,
) {
    internal var consumed: Boolean = false
    /** Set only by the native owner's separately named cashier-preview admission, under its
     * delivery gate, at the same instant it consumes this token. */
    internal var retailCashierPreview: Boolean = false
    /** Set only by the native owner's separately named operational admission, under its
     * delivery gate, at the same instant it consumes this token. */
    internal var operational: Boolean = false
    override fun toString(): String = "SelfOwnedNativeCheckpointReadDeliveryV1([REDACTED])"
}

/** A failure carries no safe-absence, rollback, close, freshness or replacement permission. */
public open class NativeHistoryUnavailable internal constructor(
    public val reason: SelfOwnedInstallationFailureV1,
) : IllegalStateException("native.history.unavailable.${reason.name.lowercase()}")

/** Returns true when [failure] is a clean native retirement refusal (`NATIVE_RETIRED`). */
public fun isNativeRetiredFailure(failure: Throwable): Boolean =
    (failure as? NativeHistoryUnavailable)?.reason == SelfOwnedInstallationFailureV1.NATIVE_RETIRED ||
        (failure as? SelfOwnedFailureV1)?.reason == SelfOwnedInstallationFailureV1.NATIVE_RETIRED

/** The native Room work slot was occupied before this invocation could be submitted. */
public class NativeRoomWorkBusyBeforeSubmission internal constructor() :
    NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.BUSY)

/*
 * Native A0b joins. These are exact-object, same-worker capabilities, not data deserializers.
 * D2-R never constructs a completion/retirement from a parsed snapshot or a successful read.
 * The actual writer/startup producer must retain and validate each object in its owner registry.
 * The closed-scan ACK recovery producer may rebind an already native-settled C1 only; it
 * cannot manufacture missing settlement. The separate pending-C1 coordinator must first
 * force original-attempt denial, fully scan the original database and complete both real
 * closes before its distinct positive classification; absent/ambiguous work remains held.
 */
public class OriginalInstallationProposal internal constructor(
    internal val ownerIdentity: Any,
    internal val proposalIdentity: Any,
    public val snapshot: LocalBranchInstallationSnapshotV2,
    internal val retainedGeneration: Long,
    internal val retainedDigest: PayloadDigest,
) {
    override fun toString(): String = "OriginalInstallationProposalV2([REDACTED])"
}

public class OriginalInstallationAttempt internal constructor(
    internal val ownerIdentity: Any,
    internal val attemptIdentity: Any,
    public val snapshot: LocalBranchInstallationSnapshotV2,
    public val facts: LocalInstallationAttemptFactsV2,
    internal val denialGeneration: Long,
) {
    override fun toString(): String = "OriginalInstallationAttemptV2([REDACTED])"
}

public class OriginalInstallationCompletion internal constructor(
    internal val ownerIdentity: Any,
    internal val completionIdentity: Any,
    public val snapshot: LocalBranchInstallationSnapshotV2,
    public val facts: LocalInstallationAttemptFactsV2,
    public val approvals: LocalInstallationOriginalApprovalsV2,
    public val receipt: LocalBranchInstallationReceiptV2,
    public val childFacts: LocalInstallationCompletedChildFactsV2,
    internal val settledGeneration: Long,
    internal val settledRecordDigest: PayloadDigest,
) {
    override fun toString(): String = "OriginalInstallationCompletionV2([REDACTED])"
}

public class OriginalAttemptRetirement internal constructor(
    internal val ownerIdentity: Any,
    internal val retirementIdentity: Any,
    public val snapshot: LocalBranchInstallationSnapshotV2,
    public val facts: LocalInstallationAttemptFactsV2,
    public val fate: NativeHistoryRetirementFateV2,
    public val retirementDigest: PayloadDigest,
    evidenceBytes: ByteArray,
    internal val denialGeneration: Long,
    internal val retainedGeneration: Long,
) {
    private val evidence = evidenceBytes.copyOf()
    public fun copyEvidenceBytes(): ByteArray = evidence.copyOf()
    override fun toString(): String = "OriginalAttemptRetirementV2([REDACTED])"
}

/** Security-module implementation seam, never a supplied accepting database callback. */
internal interface SelfOwnedNativeHistoryController {
    val compositionProfile: LocalCompositionSdkProfileV1
    suspend fun readOwnedOriginalNativeBinding(): SelfOwnedNativeReadResult =
        SelfOwnedNativeReadResult.Unresolved(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
    suspend fun readOwnedOriginalNativeBindingV2(): SelfOwnedNativeReadResultV2 =
        SelfOwnedNativeReadResultV2.Unresolved(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
    suspend fun snapshotOriginal(): OriginalNativeHistorySnapshot
    suspend fun openOriginalReadOnly(): SelfOwnedNativeHistoryReadSession
    suspend fun openSettledCheckpointReadOnly(): SelfOwnedNativeHistoryCheckpointReadSession =
        throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
    suspend fun openReceiptMembershipData(session: SelfOwnedNativeHistoryReadSession): SelfOwnedNativeReceiptMembershipData =
        throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
    suspend fun prepareReceiptMembershipDataAfterClosedRead(afterClose: OriginalNativeHistorySnapshot,
        data: SelfOwnedNativeReceiptMembershipData): Unit =
        throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
    suspend fun openEmptyReceiptMembershipDataAfterCommittedInstallation(
        settlement: SelfOwnedNativeRoomSettlement): SelfOwnedNativeReceiptMembershipData =
        throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
    suspend fun reobserveAfterActualClose(close: SelfOwnedNativeHistoryReadClosed): OriginalNativeHistorySnapshot
    suspend fun reobserveCheckpointReadAfterActualClose(
        close: SelfOwnedNativeHistoryCheckpointReadClosed,
    ): OriginalNativeHistorySnapshot = throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
    suspend fun reobserveCheckpointReadForAdmissionAfterActualClose(
        close: SelfOwnedNativeHistoryCheckpointReadClosed,
    ): SelfOwnedNativeCheckpointReadDelivery = throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
    fun abandonCheckpointReadDelivery(delivery: SelfOwnedNativeCheckpointReadDelivery): Unit =
        throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
    fun completeOriginalReadDelivery(afterClose: OriginalNativeHistorySnapshot)
    suspend fun requireUnborrowedRoomEntry()
    suspend fun <T> runRoomWork(block: suspend () -> T, discard: suspend (T) -> Unit): T
    fun retainOriginalRoomClose(databaseIdentity: Any, closeActualRoom: () -> Unit)
    suspend fun prepareActualRoomClose()
    suspend fun recoverOriginalRollbackPager()
    suspend fun observePendingOrdinaryRoomSqlCut(): NativeHistoryPendingRoomSqlCut =
        throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
    suspend fun readWitnessedPendingOrdinaryRoomChild(
        verifyState: (NativeHistoryWitnessedPendingChild, NativeHistoryWitnessedPendingStateNodes) -> Unit,
    ): NativeHistoryWitnessedPendingChild? = throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
    suspend fun settleWitnessedPendingOrdinaryRoomChild(
        verifyState: (NativeHistoryWitnessedPendingChild, NativeHistoryWitnessedPendingStateNodes) -> Unit,
        verifyClosedBody: (NativeHistoryWitnessedPendingChild) -> Unit,
    ): OriginalNativeHistorySnapshot? = throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
    suspend fun abandonUnsubmittedOrdinaryRoomChild(): OriginalNativeHistorySnapshot? =
        throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
    suspend fun beginRoomFrame(): SelfOwnedNativeRoomFrame
    suspend fun beginReadOnlyRoomFrame(): SelfOwnedNativeRoomFrame = beginRoomFrame()
    suspend fun captureBackupSnapshot(destinationPath: String): SelfOwnedNativeBackupCapture =
        throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
    suspend fun beginApprovedCommandRoomFrame(operationId: DomainId): SelfOwnedNativeRoomFrame =
        throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
    suspend fun prepareRoomChild(frame: SelfOwnedNativeRoomFrame, child: NativeHistoryRecordedHeadV2,
        intent: NativeHistoryOriginalIntentV2, installation: SelfOwnedInstallationChild?,
        finalDeadline: NativeHistoryFinalDeadlineDeclaration?, protectedFinal: NativeHistoryProtectedFinalDeclaration?,
        businessPublications: NativeCompanyBusinessPublicationObservation?, businessPublicationDependencies: ByteArray?,
        ordinaryCommitEvidence: NativeOrdinaryCommitEvidenceV2?)
    fun captureRoomFinalDeadlineNow(frame: SelfOwnedNativeRoomFrame, finalWall: UtcInstant)
    fun finishRoomFrameNow(frame: SelfOwnedNativeRoomFrame)
    suspend fun settleRoomFrameAfterOuter(frame: SelfOwnedNativeRoomFrame): SelfOwnedNativeRoomSettlement
    fun retainUnknownRoomFrame(frame: SelfOwnedNativeRoomFrame)
    suspend fun readOriginalInstallationHumanReference(): LocalInstallationHumanReferenceV2
    suspend fun readOriginalCompanyAuthority(): LocalCompanyAuthorityView
    suspend fun prepareOriginalInstallation(snapshot: LocalBranchInstallationSnapshotV2): LocalCompanyInstallationAction
    suspend fun approveOriginalInstallation(action: LocalCompanyInstallationAction, headLogin: String, headSecret: CharArray): OriginalInstallationAttempt
    suspend fun armOriginalInstallation(attempt: OriginalInstallationAttempt)
    suspend fun observeOriginalInstallationCommit(attempt: OriginalInstallationAttempt): LocalInstallationCommitFactsV2
    fun admitOriginalRoomAfterClosedRead(afterClose: OriginalNativeHistorySnapshot)
    fun admitOriginalRoomAfterClosedRead(afterClose: OriginalNativeHistorySnapshot,
        data: SelfOwnedNativeReceiptMembershipData?) {
        if (data != null) throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        admitOriginalRoomAfterClosedRead(afterClose)
    }
    fun admitOriginalRoomAfterSettledCheckpointRead(delivery: SelfOwnedNativeCheckpointReadDelivery): Unit =
        throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
    fun admitOriginalRoomAfterSettledCheckpointReadForRetailCashierPreview(
        delivery: SelfOwnedNativeCheckpointReadDelivery,
    ): Unit = throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
    fun admitOriginalRoomAfterSettledCheckpointReadForOperational(
        delivery: SelfOwnedNativeCheckpointReadDelivery,
    ): Unit = throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
    suspend fun prepareOriginalAcknowledgementRecovery(afterClose: OriginalNativeHistorySnapshot)
    suspend fun fenceOriginalPendingInstallation(): OriginalNativeHistorySnapshot
    suspend fun settleOriginalPendingInstallation(afterClose: OriginalNativeHistorySnapshot,
        child: SelfOwnedInstallationChild): OriginalNativeHistorySnapshot
    suspend fun originalLocalPeer(): LocalAuthenticatedPeer
    suspend fun acknowledgeOriginalInstallation()
    suspend fun approveAdditionalBranchInstallation(
        snapshot: LocalBranchInstallationSnapshotV2,
        authorizer: AdditionalBranchInstallationAuthorizerV2,
        headLogin: String,
        headSecret: CharArray,
    ): OriginalInstallationAttempt = throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
    suspend fun acknowledgeAdditionalBranchInstallation(
        authorizer: AdditionalBranchInstallationAuthorizerV2,
    ): Unit = throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
    suspend fun originalTargetPublicKeyHex(): String =
        throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
    suspend fun originalCompanyRootIdentity(): OriginalCompanyRootIdentityV1 =
        throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
    suspend fun signInterBranchTransferCommit(message: ByteArray): ByteArray =
        throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
    val runtimeSecurity: SelfOwnedRuntimeSecurity
    fun denyDataUse()
    suspend fun close()
}

internal interface SelfOwnedNativeHistoryReadController {
    /** Older source controllers keep their exact traversal and cannot supply reset images. */
    val hasChronologicalAccountImageTraversal: Boolean get() = false
    /** Older controllers retain the old exact ACCOUNT-only grammar. */
    val hasChronologicalProtectedSeedTraversal: Boolean get() = false
    val hasDataWorkspace: Boolean get() = false
    suspend fun exceedsCommandCaptureLimits(commands: Int, versions: Int): Boolean =
        throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
    val rowBatchProfile: NativeHistoryRowBatchProfileV2 get() = NativeHistoryRowBatchProfileV2.TRANSACTIONAL
    suspend fun readSchemaPage(): NativeHistorySchemaPageV2?
    suspend fun readSchemaBatch(): List<NativeHistorySchemaPageV2> = listOfNotNull(readSchemaPage())
    suspend fun readSettledCheckpointEvent(): NativeHistoryPhysicalRowV2 =
        throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
    suspend fun readCheckpointInstallationEvent(): NativeHistoryPhysicalRowV2 =
        throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
    suspend fun readSettledCheckpointBoundary(): NativeHistoryCheckpointBoundaryV1 =
        throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
    suspend fun readCheckpointNode(digest: PayloadDigest, byteLength: Int, location: ByteArray): ByteArray =
        throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
    suspend fun readInitialCheckpoint(): NativeHistoryInitialCheckpointRead? = null
    suspend fun nextRowMetadata(): NativeHistoryRowMetadataV2?
    /** Old controllers retain exactly their original metadata and cell operations. */
    suspend fun readRowBatch(): List<NativeHistoryRowBatchItemV2> =
        nextRowMetadata()?.let { listOf(NativeHistoryRowBatchItemV2(it, emptyList())) } ?: emptyList()
    suspend fun readCellChunk(): NativeHistoryCellChunkV2
    /** Compatibility path keeps the original single-chunk operation and checks. */
    suspend fun readCellBatch(): List<NativeHistoryCellChunkV2> = listOf(readCellChunk())
    /** Older source controllers refuse this additive DATA protocol; they cannot fake storage. */
    suspend fun openDataWorkspace(session: SelfOwnedNativeHistoryReadSession): SelfOwnedNativeHistoryWorkspace =
        throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
    suspend fun closeOriginalRead(): SelfOwnedNativeHistoryReadClosed
    suspend fun closeCheckpointRead(): SelfOwnedNativeHistoryCheckpointReadClosed =
        throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
}

/** Opaque native registry entry, never constructible from a transaction id or caller result. */
public class SelfOwnedNativeRoomFrame internal constructor(
    internal val ownerIdentity: Any,
    public val frameId: DomainId,
    public val original: OriginalNativeHistorySnapshot,
    internal val approvedOperationId: DomainId? = null,
    internal val readOnly: Boolean = false,
) {
    internal var nativeBegan: Boolean = false
    internal var nativeDisposition: SelfOwnedNativeSqlDisposition = SelfOwnedNativeSqlDisposition.NOT_SUBMITTED
    internal var preparedChild: NativeHistoryRecordedHeadV2? = null
    internal var requiresOrdinaryCommitWitness: Boolean = false
    internal var installationChild: SelfOwnedInstallationChild? = null
    internal var preparedIntentDigest: PayloadDigest? = null
    internal var finalDeadline: NativeHistoryFinalDeadlineDeclaration? = null
    internal var finalDeadlineDecision: NativeHistoryFinalDeadlineDecision? = null
    internal var protectedFinal: NativeHistoryProtectedFinalDeclaration? = null
    internal var protectedFinalDecision: NativeHistoryProtectedFinalDecision? = null
    internal var pendingBusinessPublicationSnapshot: NativeCompanyBusinessPublicationSnapshot? = null
    internal var registeredBusinessPublicationObservation: NativeCompanyBusinessPublicationObservation? = null
    /** Actual native-owned complete observation for this frame; null is unavailable. */
    public val originalBusinessPublicationObservation: NativeCompanyBusinessPublicationObservation?
        get() {
            registeredBusinessPublicationObservation?.let { return it }
            val snapshot = pendingBusinessPublicationSnapshot ?: return null
            return NativeCompanyBusinessPublicationObservation(this, snapshot).also {
                registeredBusinessPublicationObservation = it
            }
        }
    internal var preparedBusinessPublicationProof: NativeHistoryBusinessPublicationObservationProof? = null
    internal var finalized: Boolean = false
    internal var consumed: Boolean = false
    /** True only when no child/installation write was prepared and SQL never committed. */
    public val isCleanUnmutated: Boolean
        get() = !consumed && !finalized && preparedChild == null && installationChild == null &&
            (nativeDisposition == SelfOwnedNativeSqlDisposition.NOT_SUBMITTED ||
                nativeDisposition == SelfOwnedNativeSqlDisposition.ROLLED_BACK)
    override fun toString(): String = "SelfOwnedNativeRoomFrameV1([REDACTED])"
}
public enum class SelfOwnedNativeSqlDisposition { NOT_SUBMITTED, COMMITTED, ROLLED_BACK, UNKNOWN }
public class SelfOwnedNativeRoomSettlement internal constructor(
    public val disposition: SelfOwnedNativeSqlDisposition,
    public val original: OriginalNativeHistorySnapshot,
)
/** Canonical C1/R7 DATA; the actual driver/outer/native path or fenced complete-scan startup
 * must still settle it. Possession never proves native/SQL fate or authorizes replay. */
public class SelfOwnedInstallationChild(public val receipt: LocalBranchInstallationReceiptV2,
    public val facts: LocalInstallationCompletedChildFactsV2)

/** Same-owner concrete adapters. Not native-completeness or antirollback certificates. */
public class SelfOwnedRuntimeSecurity internal constructor(
    public val protection: DeviceProtectedLocalStorage,
    public val passwords: LocalPasswordHasher,
    public val environment: LocalAuthenticationEnvironment,
    public val entropy: LocalAuthenticationEntropy,
    public val storageKey: ProtectedStorageKeyReference,
    public val pepper: ProtectedPepperReference,
)

/** Downstream builder recognition only. A forwarding/look-alike driver cannot reuse the
 * capability: both operations require the exact native driver registered at construction. */
public interface SelfOwnedNativeRoomCoroutineDriver {
    public val ownedRoomCoroutines: SelfOwnedNativeRoomCoroutineBinding
}

/** No public constructor, supplied dispatcher, parent Job, callback or accepting verifier.
 * The concrete native owner retains the real Job tree even if the actual builder throws. */
public class SelfOwnedNativeRoomCoroutineBinding internal constructor(
    private val driver: Any,
    private val controller: SelfOwnedNativeRoomCoroutineController,
) {
    public fun contextForActualBuilder(actual: Any): CoroutineContext {
        check(actual === driver)
        return controller.queryContext()
    }
    public fun afterActualBuilder(actual: Any): Unit {
        check(actual === driver)
        controller.afterActualBuilder()
    }
}

internal interface SelfOwnedNativeRoomCoroutineController {
    fun queryContext(): CoroutineContext
    fun afterActualBuilder()
}

/** Native capture-cut facts of one backup copy: anchor generation/digest and Room identity. */
public class SelfOwnedNativeBackupCapture internal constructor(
    public val historyGeneration: Long,
    public val historyRecordDigest: PayloadDigest,
    public val roomIdentityHash: String,
    public val schemaVersion: Int,
) {
    override fun toString(): String = "SelfOwnedNativeBackupCapture([REDACTED])"
}
