package com.ukkera.pos.app.ui

/** A scalar input parser, not a float conversion. Counts are bounded for the training drawer only. */
public fun parseTrainingCash(input: String): Long? {
    val normalized = com.ukkera.pos.app.training.TrainingWorkspace.normalizeSearch(input).replace('٫', '.')
    if (!Regex("(?:0|[1-9][0-9]{0,6})(?:\\.[0-9]{1,2})?").matches(normalized)) return null
    val parts = normalized.split('.')
    return parts[0].toLong() * 100 + (parts.getOrNull(1)?.padEnd(2, '0')?.toLong() ?: 0)
}
