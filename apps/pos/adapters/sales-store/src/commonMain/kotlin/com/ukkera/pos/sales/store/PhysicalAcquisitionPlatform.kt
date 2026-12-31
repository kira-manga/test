package com.ukkera.pos.sales.store

import kotlinx.coroutines.CoroutineDispatcher

internal expect val physicalAcquisitionIoDispatcher: CoroutineDispatcher

internal interface PhysicalSyncLock {
    fun <T> withLock(block: () -> T): T
}

internal expect fun createPhysicalSyncLock(): PhysicalSyncLock
