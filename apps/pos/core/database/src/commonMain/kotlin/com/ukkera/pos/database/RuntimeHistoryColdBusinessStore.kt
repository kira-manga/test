package com.ukkera.pos.database

import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SelfOwnedNativeHistoryReadSession
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId

internal enum class RuntimeHistoryColdRowOrder { AFTER_ROW_ID, CANONICAL_KEY }

/** One scoped hydrated value; advancing or closing releases the preceding value. */
internal interface RuntimeHistoryColdCursor<T> {
    suspend fun next(): T?
    suspend fun close()
}

/** Inert, independently matched native DATA. It cannot issue historical permissions. */
internal interface RuntimeHistoryColdBusinessStore {
    val session: SelfOwnedNativeHistoryReadSession
    fun reserveOwnedBytes(bytes: Long)
    fun releaseOwnedBytes(bytes: Long)
    fun tryReserveFragmentCopy(bytes: Long): Boolean
    fun releaseFragmentCopy(bytes: Long)
    fun reserveOwnedCommand(versions: Int)
    fun releaseOwnedCommand(versions: Int)
    val tipDelta: Long
    fun currentCount(table: RuntimeHistoryTableV2): Long
    suspend fun <T> withSeedBranch(use: suspend (RuntimeHistoryRowViewV2) -> T): T
    suspend fun <T> withVersionImage(position: Long, use: suspend (RuntimeHistoryRowViewV2) -> T): T
    suspend fun <T> withBeforeKeyCut(sequence: Long, keys: List<ByteArray>, use: suspend () -> T): T
    /** Byte-for-byte crossmatch to the independently verified mutation, AFTER locator
     * and receipt classification. Exact direct BEFORE queries may share the validated
     * lineage predecessor of that mutation within this cut. Actual rows still rejoin. */
    suspend fun <T> withMatchedVersionImages(sequence: Long, count: Int, mutationWire: (Int) -> ByteArray,
        mutationKey: (Int) -> ByteArray, observe: (Int, Long, Boolean) -> Unit, use: suspend () -> T): T
    suspend fun <T> withBefore(table: RuntimeHistoryTableV2, canonicalKey: ByteArray,
        beforeSequenceExclusive: Long, use: suspend (RuntimeBusinessHistoryJoin.Mutation?) -> T): T
    suspend fun openBeforeRows(table: RuntimeHistoryTableV2, beforeSequenceExclusive: Long,
        order: RuntimeHistoryColdRowOrder = RuntimeHistoryColdRowOrder.AFTER_ROW_ID):
        RuntimeHistoryColdCursor<RuntimeBusinessHistoryJoin.Mutation>
    suspend fun openAggregateKindBefore(kind: String, beforeSequenceExclusive: Long):
        RuntimeHistoryColdCursor<RuntimeBusinessHistoryJoin.Mutation>?
    suspend fun openClaimNamespaceBefore(namespace: String, beforeSequenceExclusive: Long):
        RuntimeHistoryColdCursor<RuntimeBusinessHistoryJoin.Mutation>?
    suspend fun prepareCurrentFoodJoinHeadroom() {}
    suspend fun openReceiptEventsBefore(saleId: DomainId, beforeSequenceExclusive: Long):
        RuntimeHistoryColdCursor<RuntimeBusinessHistoryJoin.Mutation>?
    suspend fun openReceiptMembershipBefore(namespace: String, prefix: String, beforeSequenceExclusive: Long):
        RuntimeHistoryColdCursor<RuntimeBusinessHistoryJoin.Mutation>?
    suspend fun openEarlierVersions(table: RuntimeHistoryTableV2, canonicalKey: ByteArray?,
        beforeSequenceExclusive: Long): RuntimeHistoryColdCursor<RuntimeBusinessHistoryJoin.Mutation>
    fun hasJournalOperationBefore(operation: OperationId, beforeSequenceExclusive: Long): Boolean?
    suspend fun openStockRangeBefore(query: StockQueryV2, beforeSequenceExclusive: Long):
        RuntimeHistoryColdCursor<StockIndexRecordV2>
    suspend fun openEarlierOperations(beforeSequenceExclusive: Long): RuntimeHistoryColdCursor<OperationId>
    suspend fun markBusinessJoined(header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest,
        producer: StreamedProducerIdentityV2, streamed: RetainedCommandIdentityV2?)
    suspend fun joinedAggregateWriter(header: RuntimeHistoryEventHeaderV2,
        mutation: RuntimeBusinessHistoryJoin.Mutation): StreamedProducerIdentityV2?
    suspend fun matchesJoinedStreamedWriter(header: RuntimeHistoryEventHeaderV2,
        mutation: RuntimeBusinessHistoryJoin.Mutation, producer: StreamedProducerIdentityV2): Boolean
    suspend fun requireBusinessClosure(expectedCommands: Long, expectedMutations: Long)
}

/** Actual rejoined objects remain registered with their original owner for this loan. */
internal interface RuntimeHistoryColdOriginalLoan {
    val session: SelfOwnedNativeHistoryReadSession
    val capture: RuntimeBusinessHistoryJoin.CommandCapture
    val original: RetainedOriginalV2
    suspend fun close()
}

/** A completed fork whose only remaining native dependencies are earlier-original loans.
 * After those are settled, retiring the fork releases only scanner-owned memory and proofs. */
internal interface RuntimeHistoryColdReplayLoan : RuntimeHistoryColdOriginalLoan {
    suspend fun settleEarlierLoans()
    fun retireSettled()
}

/** Replays genuine seed, authorization and original/producer checks in the same session.
 * Multiple borrowers can use the same still-live, fully joined original owner. A stored
 * joined marker or decoded capture cannot supply this capability. */
internal interface RuntimeHistoryColdOriginalRejoin {
    suspend fun byOperation(requestingJoin: RuntimeBusinessHistoryJoin,
        before: RuntimeBusinessHistoryJoin.CommandCapture, operationId: OperationId): RuntimeHistoryColdOriginalLoan?
    suspend fun bySequence(requestingJoin: RuntimeBusinessHistoryJoin,
        before: RuntimeBusinessHistoryJoin.CommandCapture, sequence: Long): RuntimeHistoryColdOriginalLoan?
    /** Only the same owner's closed current-FOOD census may borrow through its actual
     * native tip. This is not a fabricated later command or an admission capability. */
    suspend fun byCurrentFoodSequence(requestingJoin: RuntimeBusinessHistoryJoin,
        sequence: Long): RuntimeHistoryColdOriginalLoan?
}
