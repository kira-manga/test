package com.ukkera.pos.database

import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId

/** Read-only adapter over the genuine native BEFORE cut for shared setup effect verification.
 * It supplies neither a current saved original nor authentication, admission or mutable state. */
public class RuntimeHistoricalSetupReadView(private val command: RuntimeHistoricalCommand) : CommandReadView {
    private val pagination = RuntimeHistoricalKeyPaginationCache(command)
    override val scope: BranchScope get() = command.scope
    override suspend fun aggregate(key: AggregateKey): StoredAggregate? = command.aggregate(key)
    override suspend fun claim(key: ClaimKey): DomainId? = command.claim(key)
    override suspend fun retainedCommand(operationId: OperationId): RetainedCommandEvidence? =
        (command.earlierOriginal(operationId) as? RetainedOriginalV2.Legacy)?.evidence

    /** The SAME native BEFORE cut, with the original's real loan confined to [use].
     * Only copied setup observations may escape; this does not manufacture a current
     * relational read view or reopen today's SQL as historical stock authority. */
    public suspend fun <T> withEarlierOriginal(operationId: OperationId,
        use: suspend (RetainedOriginalV2?) -> T): T = command.withEarlierOriginal(operationId, use)

    override suspend fun aggregateKeys(kind: String, after: DomainId?, limit: Int): AggregateKeyPage =
        pagination.aggregateKeys(kind, after, limit)

    override suspend fun claimKeys(namespace: String, prefix: String, after: String?, limit: Int): ClaimKeyPage =
        pagination.claimKeys(namespace, prefix, after, limit)
}
