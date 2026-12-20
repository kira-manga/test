package com.ukkera.pos.app

internal interface RouteCheckpointLock {
    fun <T> withLock(block: () -> T): T
}

internal expect fun createRouteCheckpointLock(): RouteCheckpointLock
