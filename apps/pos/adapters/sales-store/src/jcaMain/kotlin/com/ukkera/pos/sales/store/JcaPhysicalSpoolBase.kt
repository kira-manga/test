package com.ukkera.pos.sales.store

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock

internal class JcaPhysicalSpoolBusy : Exception()

/** A non-evicting in-process ownership guard, NEVER a physical-capacity or lifetime authority. */
internal class JcaPhysicalSpoolProcessOwner private constructor(private val directoryIdentity: String) {
    fun requireCurrent() { check(owners[directoryIdentity] === this) }
    fun release(): Boolean = owners.remove(directoryIdentity, this)

    companion object {
        private val owners = ConcurrentHashMap<String, JcaPhysicalSpoolProcessOwner>()
        fun acquire(directoryIdentity: String): JcaPhysicalSpoolProcessOwner {
            val owner = JcaPhysicalSpoolProcessOwner(directoryIdentity)
            if (owners.putIfAbsent(directoryIdentity, owner) != null) throw JcaPhysicalSpoolBusy()
            return owner
        }
    }
}

/**
 * Shared JCA/JVM/Android lock, lease, range-validation, retirement, and close orchestration for
 * preallocated physical spool files. Subclasses implement only OS-specific FD/flock/fallocate/ACL
 * checks and byte IO.
 */
internal abstract class AbstractJcaPhysicalSpoolFile(
    protected val processOwner: JcaPhysicalSpoolProcessOwner,
    protected val layout: PhysicalNativeLayoutV1,
    protected var initializing: Boolean,
) : PhysicalSpoolFile {
    protected val mutex: ReentrantLock = ReentrantLock()
    protected val closed: AtomicBoolean = AtomicBoolean(false)
    protected val retired: AtomicBoolean = AtomicBoolean(false)
    private var cleanupResult: LocalPhysicalSpoolClose? = null
    private val leaseDenials = ConcurrentHashMap<PhysicalSpoolLease, () -> Unit>()

    protected abstract fun held()
    protected abstract fun current()
    protected abstract fun readBytesAt(bytes: ByteArray, offset: Long)
    protected abstract fun writeBytesAt(bytes: ByteArray, offset: Long)
    protected abstract fun closeNativeResources(): Boolean
    protected open fun onAccessFailure(failure: Exception) = Unit

    /** IO inside an access already proven by [current] at its outermost boundary needs only [held]. */
    protected fun io() {
        if (mutex.isHeldByCurrentThread) held() else current()
    }

    override fun <T> access(block: () -> T): PhysicalSpoolAccess<T> {
        if (closed.get() || retired.get()) return PhysicalSpoolAccess.Held
        if (!mutex.tryLock()) return PhysicalSpoolAccess.Busy
        // Full custody at the outermost access boundaries (and around every force); nested accesses
        // and the IO chunks inside one access keep the in-process owner/lock/descriptor checks.
        val outermost = mutex.holdCount == 1
        return try {
            if (outermost) current() else held()
            val value = block()
            if (outermost) current() else held()
            PhysicalSpoolAccess.Value(value)
        } catch (failure: Exception) {
            onAccessFailure(failure)
            retired.set(true)
            denyLeases()
            PhysicalSpoolAccess.Held
        } finally {
            mutex.unlock()
        }
    }

    override fun read(offset: Int, size: Int): ByteArray {
        layout.range(offset, size)
        return readRange(offset, size)
    }

    override fun readCatalogueEntries(firstSlot: Int, count: Int): ByteArray {
        val offset = layout.catalogueEntryOffset(firstSlot, count)
        return readRange(offset, count * LocalPhysicalJournalFormatV1.CELL_BYTES)
    }

    override fun readJournalCapacity(region: PhysicalJournalCapacityRegion): ByteArray {
        check(layout == PhysicalNativeLayoutV1.JOURNAL)
        return readRange(region.first.offset, region.byteLength)
    }

    private fun readRange(offset: Int, size: Int): ByteArray {
        io()
        check(!initializing)
        val bytes = ByteArray(size)
        var transferred = false
        try {
            readBytesAt(bytes, offset.toLong())
            io()
            transferred = true
            return bytes
        } finally {
            if (!transferred) bytes.fill(0)
        }
    }

    override fun overwrite(offset: Int, bytes: ByteArray) {
        layout.range(offset, bytes.size, writable = true)
        io()
        check(!initializing)
        writeBytesAt(bytes, offset.toLong())
        io()
    }

    override fun capture(onRetirement: () -> Unit): PhysicalSpoolLease? {
        var candidate: PhysicalSpoolLease? = null
        var transferred = false
        var failure: Throwable? = null
        try {
            val result = access {
                val lease = object : PhysicalSpoolLease {
                    private val released = AtomicBoolean(false)
                    override fun release() { if (released.compareAndSet(false, true)) leaseDenials.remove(this) }
                }
                // Retain ownership before registration and before access constructs Value.
                // Failure at either later step must release this exact memory registration.
                candidate = lease
                leaseDenials[lease] = onRetirement
                lease
            }
            if (result is PhysicalSpoolAccess.Value) {
                val lease = result.value
                check(lease === candidate)
                transferred = true
                return lease
            }
            return null
        } catch (caught: Throwable) {
            failure = caught
            throw caught
        } finally {
            if (!transferred) cleanupUntransferredPhysicalSpoolCapture(candidate, onRetirement, failure)
        }
    }

    private fun denyLeases() {
        leaseDenials.values.forEach { deny -> try { deny() } catch (_: Exception) { retired.set(true) } }
    }

    override fun canCloseArchivedFile(): Boolean =
        !closed.get() && !retired.get() && !mutex.isLocked && leaseDenials.isEmpty()

    override fun close(): LocalPhysicalSpoolClose {
        closed.set(true) // publication/admission stops before waiting for native IO, not after it
        denyLeases()
        mutex.lock()
        try {
            cleanupResult?.let { return it }
            if (leaseDenials.isNotEmpty()) return LocalPhysicalSpoolClose.HELD
            var complete = closeNativeResources()
            // Uncertain close retains the process claim permanently; no eviction/automatic repair.
            if (complete) complete = processOwner.release()
            return (if (complete) LocalPhysicalSpoolClose.CLOSED else LocalPhysicalSpoolClose.HELD).also {
                cleanupResult = it
                if (!complete) retired.set(true)
            }
        } finally {
            mutex.unlock()
        }
    }
}
