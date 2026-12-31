package com.ukkera.pos.sales.store

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import platform.Foundation.NSLock

internal actual val physicalAcquisitionIoDispatcher: CoroutineDispatcher = Dispatchers.IO

internal actual fun createPhysicalSyncLock(): PhysicalSyncLock = object : PhysicalSyncLock {
    private val lock = NSLock()
    override fun <T> withLock(block: () -> T): T {
        lock.lock()
        return try {
            block()
        } finally {
            lock.unlock()
        }
    }
}
