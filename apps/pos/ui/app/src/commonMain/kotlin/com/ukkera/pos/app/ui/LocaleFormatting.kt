package com.ukkera.pos.app.ui

import com.ukkera.pos.types.Currency

/** A scalar input parser, not a float conversion. Counts are bounded for the training drawer only. */
public fun parseTrainingCash(input: String, currency: Currency = Currency.EGP): Long? {
    val normalized = com.ukkera.pos.app.training.TrainingWorkspace.normalizeSearch(input).replace('٫', '.')
    val decimals = currency.fractionDigits
    val pattern = if (decimals <= 0) {
        Regex("(?:0|[1-9][0-9]{0,6})")
    } else {
        Regex("(?:0|[1-9][0-9]{0,6})(?:\\.[0-9]{1,$decimals})?")
    }
    if (!pattern.matches(normalized)) return null
    val parts = normalized.split('.')
    var scale = 1L
    repeat(decimals) { scale *= 10L }
    return parts[0].toLong() * scale + (parts.getOrNull(1)?.padEnd(decimals, '0')?.toLong() ?: 0L)
}
