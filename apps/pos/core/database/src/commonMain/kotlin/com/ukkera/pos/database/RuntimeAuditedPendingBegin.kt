package com.ukkera.pos.database

import com.ukkera.pos.security.NativeHistoryRecordedHeadV2
import com.ukkera.pos.security.NativeOrdinaryRoomSubmission
import com.ukkera.pos.security.OriginalNativeHistorySnapshot
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SelfOwnedNativeHistoryCustody
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** A single normal recovery decision's checked data. The existing native witnessed pager
 * still authenticates and consumes the exact durable child before it can be settled. */
internal class RuntimeAuditedPendingBegin private constructor(
    private val original: OriginalNativeHistorySnapshot,
    private val child: NativeHistoryRecordedHeadV2,
) {
    fun requireExact(actual: OriginalNativeHistorySnapshot, selected: RuntimeHistoryPendingOrderSelection) {
        historyShapeV2(actual.lifetimeId == original.lifetimeId && actual.recordDigest == original.recordDigest &&
            actual.record.pending?.ordinarySubmission == NativeOrdinaryRoomSubmission.SUBMISSION_ALLOWED &&
            selected.recordDigest == original.recordDigest && selected.child == child &&
            selected.action == SecurityAction.COLLECTION_BEGIN)
    }

    companion object {
        suspend fun verify(
            custody: SelfOwnedNativeHistoryCustody,
            original: OriginalNativeHistorySnapshot,
            witnessed: RuntimeHistoryPendingOrderSelection,
            producer: RuntimeHistoryBusinessProducer,
            stockCodec: StockCanonicalProjectionV2,
        ): RuntimeAuditedPendingBegin? = custody.runRoomWork(block = {
            val pending = checkNotNull(original.record.pending)
            historyShapeV2(pending.ordinarySubmission == NativeOrdinaryRoomSubmission.SUBMISSION_ALLOWED &&
                witnessed.action == SecurityAction.COLLECTION_BEGIN && witnessed.child == pending.child &&
                witnessed.recordDigest == original.recordDigest)
            val session = custody.openOriginalReadOnly()
            var closeStarted = false
            try {
                historyShapeV2(session.original.recordDigest == original.recordDigest &&
                    session.original.lifetimeId == original.lifetimeId)
                // This is the ordinary complete installed comparator, including the current
                // protected ledger census and the actual normalized Begin and predecessors.
                // A pending audit produces no membership delivery or RUN admission.
                val audit = RuntimeHistoryScanner.scanOriginal(session, producer, stockCodec)
                closeStarted = true
                val closed = withContext(NonCancellable) { session.closeOriginalRead() }
                val after = custody.reobserveAfterActualClose(closed)
                historyShapeV2(after.recordDigest == original.recordDigest && after.lifetimeId == original.lifetimeId &&
                    after.record.nativeDatabase == original.record.nativeDatabase)
                custody.completeOriginalReadDelivery(after)
                val expectedHold = RuntimeHistoryReadHold.ORIGINAL_INSTALLATION_NATIVE_COMPLETION_UNRESOLVED
                if (audit.holds != setOf(expectedHold) || audit.recordDigest != after.recordDigest ||
                    audit.observedPendingChild != pending.child) null
                else RuntimeAuditedPendingBegin(after, pending.child)
            } catch (failure: Throwable) {
                if (!closeStarted) withContext(NonCancellable) {
                    try { session.closeOriginalRead() } catch (cleanup: Throwable) {
                        if (cleanup !== failure) failure.addSuppressed(cleanup)
                    }
                }
                throw failure
            }
        }, discard = {})
    }
}
