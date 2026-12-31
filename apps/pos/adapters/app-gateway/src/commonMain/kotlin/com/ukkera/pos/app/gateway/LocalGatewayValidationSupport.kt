package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.LocalRecordValue
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.sales.store.LocalFoodStorageRevisionV1
import com.ukkera.pos.types.DomainId
import kotlinx.serialization.KSerializer

/**
 * Validates strict ascending distinct page coordinates, cursor lower-bound, exact single-ID
 * selection, page limit, and `nextAfter` tail alignment. Throws `GatewayFailure(UNAVAILABLE)` on
 * any mismatch.
 */
internal fun requireSortedPageCoordinates(
    ids: List<DomainId>,
    after: DomainId?,
    nextAfter: DomainId?,
    limit: Int,
    exactId: DomainId? = null,
    allowFilteredNextAfter: Boolean = false,
) {
    if (ids.size > limit ||
        ids.distinct().size != ids.size ||
        exactId != null && (ids.any { it != exactId } || nextAfter != null) ||
        ids.zipWithNext().any { (a, b) -> a.value >= b.value } ||
        after != null && ids.any { it.value <= after.value }
    ) {
        unavailable()
    }
    if (nextAfter != null) {
        if (allowFilteredNextAfter) {
            if ((after != null && nextAfter.value <= after.value) || ids.any { it.value > nextAfter.value }) unavailable()
        } else if (ids.isEmpty() || nextAfter != ids.last()) {
            unavailable()
        }
    }
}

/**
 * Decodes a flat canonical JSON read selector (only scalar fields — rejects nested `{}`/`[]`
 * structures before instantiating any serializer object graph) using the shared strict [journalJson].
 */
internal fun <T> decodeFlatReadSelector(
    payload: StoredBytes,
    serializer: KSerializer<T>,
    maxBytes: Int = 2_048,
): T {
    require(payload.size <= maxBytes)
    val text = payload.copyBytes().useWiped { it.decodeToString(throwOnInvalidSequence = true) }
    require(text.count { it == '{' } == 1 && text.count { it == '}' } == 1 && text.none { it == '[' || it == ']' })
    return journalJson.decodeFromString(serializer, text)
}

/**
 * Formats recorded food storage revisions into bounded 2048-char blocks (max 31 blocks) without
 * dropping any recorded revision.
 */
internal fun formatFoodRecordedRevisions(
    rows: List<LocalFoodStorageRevisionV1>,
    problemOnOverflow: LocalServiceProblem = LocalServiceProblem.UNAVAILABLE,
): List<LocalRecordValue> {
    val blocks = mutableListOf<LocalRecordValue>()
    var block = ""
    fun flush() {
        if (block.isNotEmpty()) {
            blocks += recordValue(text("Recorded storage generations", "مراجعات التخزين المسجلة"), literal(block))
        }
        block = ""
    }
    for (row in rows) {
        val line = "${row.kind} · \u2066${row.id.value}\u2069 · ${row.storageRevision.value}"
        if (line.length > 2048) throw GatewayFailure(problemOnOverflow)
        if (block.length + line.length + 1 > 2048) flush()
        block += (if (block.isEmpty()) "" else "\n") + line
    }
    flush()
    if (blocks.size > 31) throw GatewayFailure(problemOnOverflow)
    return blocks
}
