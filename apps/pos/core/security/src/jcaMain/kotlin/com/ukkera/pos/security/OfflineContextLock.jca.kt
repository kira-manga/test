package com.ukkera.pos.security

internal actual class OfflineContextLock actual constructor() {
    actual fun <T> withLock(block: () -> T): T = synchronized(this) { block() }
}
