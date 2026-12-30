package com.ukkera.pos.app.ui

/**
 * Pure-Kotlin Unicode Left-to-Right Isolate (LRI / PDI) helper shared by gateway/peripheral
 * adapters and UI formatters without pulling Compose or UI resources into adapters.
 */
object BilingualRtlCodeIsolation {
    private const val LRI: Char = '\u2066'
    private const val PDI: Char = '\u2069'

    fun isolateCode(code: String): String =
        if (code.isBlank()) code else "$LRI$code$PDI"
}
