package com.ukkera.pos.database

import com.ukkera.pos.types.DomainId

/**
 * Optional DATA index built from the complete, independently matched native stock
 * lineages of one cold read. It bounds the owners to consider for a retaining
 * allocation range, but never returns a row or confers authority. Any unmatched owner,
 * deletion, changing selector, unexpected lifecycle or lack of space leaves the
 * original range traversal responsible for qualification.
 */
internal class RuntimeHistoryColdReservationTimeline(private val memory: RuntimeHistoryColdMemory) {
    private class Reservation(val id: DomainId) {
        var firstAllocation = Long.MAX_VALUE
        var start = 0L
        var end = Long.MAX_VALUE
        var last = 0L
        var version = 0L
    }

    private val reservations = mutableMapOf<DomainId, Reservation>()
    private var charged = 0L
    val retainedBytes: Long get() = charged
    private var enabled = true
    private var byStart: List<Reservation>? = null
    private var latestEnd: LongArray? = null

    fun observeAllocation(owner: DomainId, firstSequence: Long) {
        val reservation = reservation(owner) ?: return
        reservation.firstAllocation = minOf(reservation.firstAllocation, firstSequence)
    }

    fun observeReservation(id: DomainId, sequence: Long, version: Long, retainsStock: Boolean) {
        val reservation = reservation(id) ?: return
        if (version != reservation.version + 1L || sequence <= reservation.last ||
            (version == 1L && !retainsStock) || (retainsStock && reservation.end != Long.MAX_VALUE)) {
            clear()
            return
        }
        if (version == 1L) reservation.start = sequence
        if (!retainsStock) reservation.end = minOf(reservation.end, sequence)
        reservation.last = sequence
        reservation.version = version
    }

    fun seal() {
        if (!enabled) return
        if (reservations.values.any { it.start <= 0L || it.start > it.firstAllocation }) {
            clear()
            return
        }
        val retained = reservations.size.toLong() * 3 * Long.SIZE_BYTES + ARRAY_OVERHEAD
        if (!reserve(retained)) { clear(); return }
        val owners = reservations.values.sortedBy { it.start }
        val ends = LongArray(owners.size)
        // Use the midpoint as the node for each start-ordered subtree. The
        // maximum end allows a historical cut to discard a fully settled subtree.
        fun index(first: Int, after: Int): Long {
            if (first == after) return 0L
            val middle = (first + after) ushr 1
            return maxOf(owners[middle].end, index(first, middle), index(middle + 1, after))
                .also { ends[middle] = it }
        }
        index(0, owners.size)
        reservations.clear()
        byStart = owners
        latestEnd = ends
    }

    fun provesEmpty(beforeExclusive: Long): Boolean {
        return visitActive(beforeExclusive) { false }
    }

    suspend fun <T> withActiveOwners(beforeExclusive: Long, use: suspend (List<DomainId>?) -> T): T {
        if (byStart == null || LOOKUP_BYTES > RuntimeHistoryColdMemory.MAX_BYTES - memory.retainedBytes) return use(null)
        memory.reserve(LOOKUP_BYTES)
        try {
            val owners = ArrayList<DomainId>(MAX_ACTIVE_OWNERS)
            val complete = visitActive(beforeExclusive) { owner ->
                if (owners.size == MAX_ACTIVE_OWNERS) false else { owners.add(owner); true }
            }
            return use(owners.takeIf { complete })
        } finally { memory.release(LOOKUP_BYTES) }
    }

    private fun visitActive(before: Long, visit: (DomainId) -> Boolean): Boolean {
        val owners = byStart ?: return false
        val ends = checkNotNull(latestEnd)
        fun visitRange(first: Int, after: Int): Boolean {
            if (first == after || owners[first].start >= before) return true
            val middle = (first + after) ushr 1
            if (ends[middle] < before) return true
            val owner = owners[middle]
            return visitRange(first, middle) &&
                (owner.start >= before || owner.end < before || visit(owner.id)) &&
                visitRange(middle + 1, after)
        }
        return visitRange(0, owners.size)
    }

    fun clear() {
        enabled = false
        reservations.clear()
        byStart = null
        latestEnd?.fill(0); latestEnd = null
        memory.release(charged); charged = 0L
    }

    private fun reservation(id: DomainId): Reservation? {
        if (!enabled) return null
        reservations[id]?.let { return it }
        if (!reserve(RESERVATION_BYTES)) { clear(); return null }
        return Reservation(id).also { reservations[id] = it }
    }

    private fun reserve(bytes: Long): Boolean {
        if (bytes > MAX_BYTES - charged || bytes > RuntimeHistoryColdMemory.MAX_BYTES - memory.retainedBytes) return false
        memory.reserve(bytes)
        charged += bytes
        return true
    }

    private companion object {
        const val RESERVATION_BYTES = 512L
        const val ARRAY_OVERHEAD = 128L
        const val MAX_BYTES = 2L * 1024 * 1024
        const val MAX_ACTIVE_OWNERS = 64
        const val LOOKUP_BYTES = 4_096L
    }
}
