package com.ukkera.pos.app

import java.util.concurrent.locks.ReentrantLock

internal actual fun createRouteCheckpointLock(): RouteCheckpointLock = object : RouteCheckpointLock {
    private val delegate = ReentrantLock()
    override fun <T> withLock(block: () -> T): T {
        delegate.lock()
        return try { block() } finally { delegate.unlock() }
    }
}
