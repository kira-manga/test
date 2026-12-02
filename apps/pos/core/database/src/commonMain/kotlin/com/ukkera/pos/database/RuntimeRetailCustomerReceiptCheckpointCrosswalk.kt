package com.ukkera.pos.database

import com.ukkera.pos.security.StateTreeNodeLocationV1
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.NativeHistoryRecordedHeadV2
import com.ukkera.pos.security.OriginalNativeHistorySnapshot
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SelfOwnedNativeHistoryCheckpointReadSession
import com.ukkera.pos.security.SelfOwnedNativeHistoryReadSession
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Closed-admission receipt membership authority. Neither variant is constructible from
 * a scalar acceptance flag, caller callback, or arbitrary DTO.
 */
internal sealed class RuntimeRetailCustomerReceiptMembershipAuthority {
    abstract val classifier: RuntimeRetailCustomerReceiptEventClassifier
    abstract val scope: BranchScope
    abstract val recordDigest: PayloadDigest

    /** Existing fully audited route: retains the parked secondary native scratch index. */
    internal class AuditedScratch internal constructor(
        val seed: RuntimeRetailCustomerReceiptMembershipSeed,
    ) : RuntimeRetailCustomerReceiptMembershipAuthority() {
        override val classifier: RuntimeRetailCustomerReceiptEventClassifier get() = seed.classifier
        override val scope: BranchScope get() = seed.scope
        override val recordDigest: PayloadDigest get() = seed.recordDigest
        override fun toString(): String = "RuntimeRetailCustomerReceiptMembershipAuthority.AuditedScratch([REDACTED])"
    }

    /**
     * Held checkpoint-rooted route (zero secondary native scratch index). Constructible
     * from a verified audit crosswalk or the classifier profile pinned by the settled
     * checkpoint. Both bind the exact classifier, lifetime, allocation, settled parent and
     * root. Shortened RUN admission remains disabled.
     */
    internal class CheckpointRoot private constructor(
        override val classifier: RuntimeRetailCustomerReceiptEventClassifier,
        override val scope: BranchScope,
        override val recordDigest: PayloadDigest,
        val lifetimeId: DomainId,
        val allocationDigest: PayloadDigest,
        val settledParent: NativeHistoryRecordedHeadV2,
        val stateRoot: RuntimeStateTreeRootV1,
    ) : RuntimeRetailCustomerReceiptMembershipAuthority() {
        internal fun matchesOpenedOriginal(opened: OriginalNativeHistorySnapshot): Boolean =
            opened.lifetimeId == lifetimeId &&
                opened.recordDigest == recordDigest &&
                opened.record.allocation.digest == allocationDigest &&
                opened.record.allocation.coordinates.scope == scope &&
                opened.record.parent == settledParent &&
                opened.record.pending == null &&
                opened.record.issuerAcknowledgement != null &&
                opened.record.firstChild != null &&
                opened.record.receipt != null

        override fun toString(): String = "RuntimeRetailCustomerReceiptMembershipAuthority.CheckpointRoot([REDACTED])"

        internal companion object {
            /** The installed writer records membership from every actual EVENT insert. A
             * common classifier profile must cover that entire sequence of inserts. */
            internal suspend fun verifySettledProfile(
                session: SelfOwnedNativeHistoryCheckpointReadSession,
                stateRoot: RuntimeStateTreeRootV1,
                nodes: RuntimeStateTreeNodeStoreV1,
                classifier: RuntimeRetailCustomerReceiptEventClassifier,
            ): CheckpointRoot? {
                val expected = classifier.checkpointProfile ?: return null
                val original = session.original
                val record = original.record
                val parent = checkNotNull(record.parent)
                historyShapeV2(record.pending == null && record.issuerAcknowledgement != null &&
                    record.firstChild != null && record.receipt != null)
                val span = RuntimeHistoryStateValues.receiptEventSpan(stateRoot, nodes)
                val recorded = RuntimeHistoryStateValues.receiptClassifierProfile(stateRoot, nodes)
                if (span == null) {
                    historyShapeV2(recorded == null)
                    RuntimeHistoryStateValues.requireEmptyReceiptEvents(stateRoot, nodes)
                } else {
                    historyShapeV2(span.firstInsert in 2L..parent.historySequence && span.lastDelete == 0L)
                    if (recorded != expected) return null
                }
                val allocation = record.allocation
                return CheckpointRoot(classifier, allocation.coordinates.scope, original.recordDigest,
                    original.lifetimeId, allocation.digest, parent, stateRoot)
            }

            internal fun fromVerifiedBinding(binding: RuntimeRetailCustomerReceiptCheckpointBinding): CheckpointRoot =
                CheckpointRoot(
                    classifier = binding.classifier,
                    scope = binding.scope,
                    recordDigest = binding.recordDigest,
                    lifetimeId = binding.lifetimeId,
                    allocationDigest = binding.allocationDigest,
                    settledParent = binding.settledParent,
                    stateRoot = binding.stateRoot,
                )
        }
    }
}

/**
 * Verified binding between an authenticated settled checkpoint state root, its exact
 * `RETAIL_CUSTOMER_RECEIPT_EVENTS` membership crosswalk, and the exact installed classifier.
 *
 * Private constructor: can ONLY be minted by [RuntimeRetailCustomerReceiptAuditedSummary.verifyAgainstSettledCheckpoint]
 * against the exact live native read session. Holding a binding grants neither native custody
 * nor Room admission.
 */
internal class RuntimeRetailCustomerReceiptCheckpointBinding private constructor(
    val classifier: RuntimeRetailCustomerReceiptEventClassifier,
    val scope: BranchScope,
    val recordDigest: PayloadDigest,
    val lifetimeId: DomainId,
    val allocationDigest: PayloadDigest,
    val settledParent: NativeHistoryRecordedHeadV2,
    val stateRoot: RuntimeStateTreeRootV1,
    val verifiedReceiptCount: Long,
) {
    internal fun matches(original: OriginalNativeHistorySnapshot): Boolean =
        original.lifetimeId == lifetimeId &&
            original.recordDigest == recordDigest &&
            original.record.allocation.digest == allocationDigest &&
            original.record.allocation.coordinates.scope == scope &&
            original.record.parent == settledParent &&
            original.record.pending == null &&
            original.record.issuerAcknowledgement != null &&
            original.record.firstChild != null &&
            original.record.receipt != null

    internal fun toHeldAuthority(): RuntimeRetailCustomerReceiptMembershipAuthority.CheckpointRoot =
        RuntimeRetailCustomerReceiptMembershipAuthority.CheckpointRoot.fromVerifiedBinding(this)

    override fun toString(): String = "RuntimeRetailCustomerReceiptCheckpointBinding([REDACTED])"

    internal companion object {
        internal fun createVerified(
            classifier: RuntimeRetailCustomerReceiptEventClassifier,
            scope: BranchScope,
            recordDigest: PayloadDigest,
            lifetimeId: DomainId,
            allocationDigest: PayloadDigest,
            settledParent: NativeHistoryRecordedHeadV2,
            stateRoot: RuntimeStateTreeRootV1,
            verifiedReceiptCount: Long,
        ): RuntimeRetailCustomerReceiptCheckpointBinding = RuntimeRetailCustomerReceiptCheckpointBinding(
            classifier = classifier,
            scope = scope,
            recordDigest = recordDigest,
            lifetimeId = lifetimeId,
            allocationDigest = allocationDigest,
            settledParent = settledParent,
            stateRoot = stateRoot,
            verifiedReceiptCount = verifiedReceiptCount,
        )
    }
}

/**
 * Closed-scan receipt crosswalk proof summary bound to the exact live native read session.
 * Every audited receipt event has already been point-verified against [pinnedRoot] during
 * the full audit; [verifyAgainstSettledCheckpoint] binds that same pinned root to the
 * boundary-authenticated checkpoint root and enforces exact namespace cardinality & structure
 * (exact membership + injectivity + cardinality, with no secondary proof hash scheme).
 */
internal class RuntimeRetailCustomerReceiptAuditedSummary private constructor(
    private val session: SelfOwnedNativeHistoryReadSession,
    val classifier: RuntimeRetailCustomerReceiptEventClassifier,
    val scope: BranchScope,
    val recordDigest: PayloadDigest,
    val observedCount: Long,
    private val pinnedRoot: RuntimeStateTreeRootV1?,
) {
    internal suspend fun verifyAgainstSettledCheckpoint(
        actualSession: SelfOwnedNativeHistoryReadSession,
        root: RuntimeStateTreeRootV1,
        nodes: RuntimeStateTreeNodeStoreV1,
    ): RuntimeRetailCustomerReceiptCheckpointBinding {
        check(actualSession === session)
        val original = actualSession.original
        val record = original.record
        val parent = record.parent ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
        historyShapeV2(
            original.recordDigest == recordDigest &&
                record.allocation.coordinates.scope == scope &&
                record.pending == null &&
                record.issuerAcknowledgement != null &&
                record.firstChild != null &&
                record.receipt != null,
        )
        if (observedCount > 0L) {
            historyShapeV2(pinnedRoot != null && pinnedRoot == root)
        } else if (pinnedRoot != null) {
            historyShapeV2(pinnedRoot == root)
        }
        verifyNamespaceCardinalityAndStructure(root, nodes, observedCount)
        return RuntimeRetailCustomerReceiptCheckpointBinding.createVerified(
            classifier = classifier,
            scope = scope,
            recordDigest = recordDigest,
            lifetimeId = original.lifetimeId,
            allocationDigest = record.allocation.digest,
            settledParent = parent,
            stateRoot = root,
            verifiedReceiptCount = observedCount,
        )
    }

    override fun toString(): String = "RuntimeRetailCustomerReceiptAuditedSummary([REDACTED])"

    internal companion object {
        private const val SCAN_PAGE_SIZE = 256

        internal fun createFromCrosswalk(
            session: SelfOwnedNativeHistoryReadSession,
            classifier: RuntimeRetailCustomerReceiptEventClassifier,
            scope: BranchScope,
            recordDigest: PayloadDigest,
            observedCount: Long,
            pinnedRoot: RuntimeStateTreeRootV1?,
        ): RuntimeRetailCustomerReceiptAuditedSummary = RuntimeRetailCustomerReceiptAuditedSummary(
            session = session,
            classifier = classifier,
            scope = scope,
            recordDigest = recordDigest,
            observedCount = observedCount,
            pinnedRoot = pinnedRoot,
        )

        /** Streams the entire `RETAIL_CUSTOMER_RECEIPT_EVENTS` namespace in bounded pages,
         * verifying canonical key/value encoding, strict key order, per-sale `<= 64` ceiling,
         * exact `AGGREGATE` presence for every leaf, and exact total cardinality. */
        suspend fun verifyNamespaceCardinalityAndStructure(
            root: RuntimeStateTreeRootV1,
            nodes: RuntimeStateTreeNodeStoreV1,
            expectedCount: Long,
        ) {
            var actualCount = 0L
            var previousKey: RuntimeStateTreeKeyV1? = null
            var currentSaleId: DomainId? = null
            var currentSaleCount = 0
            var afterExclusive: RuntimeStateTreeKeyV1? = null
            val prefix = RuntimeHistoryStateValues.receiptNamespacePrefix()
            while (true) {
                currentCoroutineContext().ensureActive()
                val scan = RuntimeStateTreeV1.scanPrefix(
                    root = root,
                    prefix = prefix,
                    limits = RuntimeStateTreeScanLimitsV1(
                        maxEntries = SCAN_PAGE_SIZE,
                        failIfTruncated = false,
                    ),
                    store = nodes,
                    afterExclusive = afterExclusive,
                ) { entry ->
                    val prior = previousKey
                    if (prior != null) historyShapeV2(prior < entry.key)
                    previousKey = entry.key
                    val (saleId, locator) = RuntimeHistoryStateValues.decodeAnyReceiptEventEntry(
                        entry.key, entry.unsafeValue(),
                    )
                    if (saleId == currentSaleId) {
                        currentSaleCount++
                    } else {
                        currentSaleId = saleId
                        currentSaleCount = 1
                    }
                    historyCapacityV2(currentSaleCount <= RuntimeRetailCustomerReceiptMembershipProfile.MAX_EVENTS)
                    val aggregateProof = RuntimeStateTreeV1.get(
                        root, RuntimeHistoryStateValues.aggregateKey(locator.key), nodes,
                    )
                    val expectedAggregate = RuntimeHistoryStateValues.aggregateValue(
                        locator.revision, locator.schema, locator.digest,
                    )
                    try {
                        historyShapeV2(
                            aggregateProof is RuntimeStateTreePointResultV1.Present &&
                                aggregateProof.entry.unsafeValue().contentEquals(expectedAggregate),
                        )
                    } finally { expectedAggregate.fill(0) }
                    actualCount = historyAddV2(actualCount, 1L, RuntimeHistoryProfileV2.MAX_EVENTS)
                }
                if (!scan.hasMore) break
                val lastKey = scan.lastKey ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
                historyShapeV2(afterExclusive == null || checkNotNull(afterExclusive) < lastKey)
                afterExclusive = lastKey
            }
            historyShapeV2(actualCount == expectedCount)
        }
    }
}

/**
 * Exact main-audit receipt checkpoint crosswalk (point membership + injectivity + cardinality,
 * with zero custom multiset hash schemes and zero unbounded in-memory maps).
 *
 * For every audited receipt EVENT derived by [RuntimeBusinessHistoryJoin] after independently
 * typed checks and installed classifier attribution, [observeAuditedReceipt] authenticates the
 * exact `(saleId, eventId)` leaf and `AGGREGATE` leaf as tree points against the same pinned
 * settled checkpoint root. Because every audited receipt EVENT is a distinct `version == 1`
 * `AGGREGATE` insert (`immutableReceiptEvents == censusReceiptEvents == observedCount`), the
 * audited set is injective; [RuntimeRetailCustomerReceiptAuditedSummary.verifyAgainstSettledCheckpoint]
 * then binds the exact same pinned root and proves exact namespace cardinality.
 */
internal class RuntimeRetailCustomerReceiptCheckpointCrosswalk private constructor(
    private val session: SelfOwnedNativeHistoryReadSession,
    val classifier: RuntimeRetailCustomerReceiptEventClassifier,
) {
    val scope: BranchScope = session.original.record.allocation.coordinates.scope
    val recordDigest: PayloadDigest = session.original.recordDigest
    private var pinnedRoot: RuntimeStateTreeRootV1? = null
    private var pinnedNodes: RuntimeStateTreeNodeStoreV1? = null
    private var finished = false
    var observedCount: Long = 0L
        private set

    fun requireClassifier(actual: RuntimeRetailCustomerReceiptEventClassifier) {
        check(classifier === actual)
    }

    suspend fun observeAuditedReceipt(saleId: DomainId, locator: RuntimeRetailCustomerReceiptEventLocator) {
        check(!finished)
        RuntimeHistoryStateValues.requireReceiptLocator(locator)
        val (root, nodes) = pinnedCheckpoint()
        RuntimeHistoryStateValues.verifyReceiptEventMembership(root, nodes, saleId, locator)
        observedCount = historyAddV2(observedCount, 1L, RuntimeHistoryProfileV2.MAX_EVENTS)
    }

    fun finishAuditedSummary(): RuntimeRetailCustomerReceiptAuditedSummary {
        check(!finished)
        finished = true
        pinnedNodes = null
        return RuntimeRetailCustomerReceiptAuditedSummary.createFromCrosswalk(
            session = session,
            classifier = classifier,
            scope = scope,
            recordDigest = recordDigest,
            observedCount = observedCount,
            pinnedRoot = pinnedRoot,
        )
    }

    private suspend fun pinnedCheckpoint(): Pair<RuntimeStateTreeRootV1, RuntimeStateTreeNodeStoreV1> {
        val existingRoot = pinnedRoot
        val existingNodes = pinnedNodes
        if (existingRoot != null && existingNodes != null) return existingRoot to existingNodes
        val physical = session.readSettledCheckpointEvent()
        val root = try {
            val event = RuntimeHistoryRowViewV2(physical).event()
            try { RuntimeHistoryStateValues.requireRoot(RuntimeHistoryCodecV2.authenticateCheckpoint(event, session.original)) }
            finally { event.header.fill(0) }
        } finally { physical.clear() }
        val ref = checkNotNull(root.nodeRefOrNull())
        val rootBytes = session.readCheckpointNode(ref.digest, ref.byteLength, StateTreeNodeLocationV1.root())
        try { RuntimeStateTreeCodecV1.decodeAndVerify(ref, rootBytes) }
        finally { rootBytes.fill(0) }
        val nodes = NativeRuntimeCheckpointNodes(session::readCheckpointNode)
        pinnedRoot = root
        pinnedNodes = nodes
        return root to nodes
    }

    override fun toString(): String = "RuntimeRetailCustomerReceiptCheckpointCrosswalk([REDACTED])"

    internal companion object {
        internal fun forMainScan(
            session: SelfOwnedNativeHistoryReadSession,
            classifier: RuntimeRetailCustomerReceiptEventClassifier,
        ): RuntimeRetailCustomerReceiptCheckpointCrosswalk =
            RuntimeRetailCustomerReceiptCheckpointCrosswalk(session, classifier)

        /** Exact point-membership + injectivity + cardinality verifier for a known expected set. */
        suspend fun verifyExactEntries(
            root: RuntimeStateTreeRootV1,
            nodes: RuntimeStateTreeNodeStoreV1,
            expected: List<Pair<DomainId, RuntimeRetailCustomerReceiptEventLocator>>,
        ) {
            val seenEvents = HashSet<DomainId>(expected.size)
            for ((saleId, locator) in expected) {
                currentCoroutineContext().ensureActive()
                historyShapeV2(seenEvents.add(locator.key.id))
                RuntimeHistoryStateValues.verifyReceiptEventMembership(root, nodes, saleId, locator)
            }
            RuntimeRetailCustomerReceiptAuditedSummary.verifyNamespaceCardinalityAndStructure(
                root, nodes, expected.size.toLong(),
            )
        }
    }
}
