package com.ukkera.pos.sales.store

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

internal actual val physicalAcquisitionIoDispatcher: CoroutineDispatcher = Dispatchers.IO

internal actual fun createPhysicalSyncLock(): PhysicalSyncLock = object : PhysicalSyncLock {
    override fun <T> withLock(block: () -> T): T = synchronized(this) { block() }
}
