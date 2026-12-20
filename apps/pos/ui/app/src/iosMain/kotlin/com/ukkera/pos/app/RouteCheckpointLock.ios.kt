package com.ukkera.pos.app

import platform.Foundation.NSRecursiveLock

internal actual fun createRouteCheckpointLock(): RouteCheckpointLock = object : RouteCheckpointLock {
    private val delegate = NSRecursiveLock()
    override fun <T> withLock(block: () -> T): T {
        delegate.lock()
        return try { block() } finally { delegate.unlock() }
    }
}
