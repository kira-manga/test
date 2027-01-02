package com.ukkera.pos.security

internal expect class OfflineContextLock() {
    fun <T> withLock(block: () -> T): T
}
