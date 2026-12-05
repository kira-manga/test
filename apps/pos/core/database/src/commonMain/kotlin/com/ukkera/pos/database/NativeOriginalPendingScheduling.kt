package com.ukkera.pos.database

import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.flow.MutableStateFlow

/** Queue credits only. Each periodic scan can have one outstanding original.
 * Cohost and remote scans share the existing total budget and cannot take each
 * other's discovery slot. The queue records no result, authority or settlement. */
internal class NativeOriginalPendingScheduling(private val maximum: Int) {
    init { require(maximum in 1..128) }

    enum class Admission { ACCEPTED, ALREADY_QUEUED, BUSY }

    private data class Pending(val ids: Set<DomainId>, val discoveries: Map<NativeOriginalDiscoverySource, DomainId>)
    private val pending = MutableStateFlow(Pending(emptySet(), emptyMap()))

    fun admit(locator: NativeOriginalIntakeLocator, discovery: NativeOriginalDiscoverySource?): Admission {
        val id = locator.clientAllocationId
        while (true) {
            val current = pending.value
            if (id in current.ids) return Admission.ALREADY_QUEUED
            if (current.ids.size >= maximum || discovery in current.discoveries) return Admission.BUSY
            val discoveries = if (discovery == null) current.discoveries else current.discoveries + (discovery to id)
            val next = Pending(current.ids + id, discoveries)
            if (pending.compareAndSet(current, next)) return Admission.ACCEPTED
        }
    }

    fun release(locator: NativeOriginalIntakeLocator) {
        val id = locator.clientAllocationId
        while (true) {
            val current = pending.value
            check(id in current.ids)
            val discovery = current.discoveries.entries.firstOrNull { it.value == id }?.key
            val discoveries = if (discovery == null) current.discoveries else current.discoveries - discovery
            val next = Pending(current.ids - id, discoveries)
            if (pending.compareAndSet(current, next)) return
        }
    }
}
