package com.ukkera.pos.types

/**
 * Violation reported by [JsonEnvelopeBounds.check] before recursive JSON parsing.
 */
public enum class JsonEnvelopeViolation {
    TOO_MANY_CHARACTERS,
    TOO_MANY_UTF8_BYTES,
    MALFORMED_UTF16,
    MAX_DEPTH_EXCEEDED,
    MAX_CONTAINERS_EXCEEDED,
    MAX_ARRAY_ELEMENTS_EXCEEDED,
    INVALID_NESTING,
    INCOMPLETE_JSON,
}

/**
 * Allocation-free bounded UTF-8 byte-length, UTF-16 surrogate validity, nesting-depth,
 * container-count, and max-array-elements pre-parser guard for canonical stored JSON envelopes.
 */
public object JsonEnvelopeBounds {
    public fun check(
        encoded: String,
        maxUtf8Bytes: Int,
        maxDepth: Int,
        maxArrayElements: Int,
        maxContainers: Int = Int.MAX_VALUE,
        maxCharacters: Int = maxUtf8Bytes,
    ): JsonEnvelopeViolation? {
        require(maxUtf8Bytes >= 0 && maxDepth > 0 && maxArrayElements > 0 && maxContainers > 0 && maxCharacters >= 0) {
            "JsonEnvelopeBounds limits must be valid"
        }
        val length = encoded.length
        if (length > maxCharacters) return JsonEnvelopeViolation.TOO_MANY_CHARACTERS
        val frameKinds = CharArray(maxDepth)
        val frameCounts = IntArray(maxDepth)
        var depth = 0
        var containers = 0
        var utf8Bytes = 0
        var quoted = false
        var escaped = false
        var i = 0
        while (i < length) {
            val character = encoded[i++]
            val code = character.code
            utf8Bytes += when {
                code < 0x80 -> 1
                code < 0x800 -> 2
                character.isHighSurrogate() -> {
                    if (i >= length || !encoded[i].isLowSurrogate()) {
                        return JsonEnvelopeViolation.MALFORMED_UTF16
                    }
                    i++
                    4
                }
                character.isLowSurrogate() -> return JsonEnvelopeViolation.MALFORMED_UTF16
                else -> 3
            }
            if (utf8Bytes > maxUtf8Bytes) return JsonEnvelopeViolation.TOO_MANY_UTF8_BYTES
            if (quoted) {
                if (escaped) escaped = false
                else if (character == '\\') escaped = true
                else if (character == '"') quoted = false
            } else when (character) {
                '"' -> quoted = true
                '{', '[' -> {
                    if (depth >= maxDepth) return JsonEnvelopeViolation.MAX_DEPTH_EXCEEDED
                    containers++
                    if (containers > maxContainers) return JsonEnvelopeViolation.MAX_CONTAINERS_EXCEEDED
                    frameKinds[depth] = character
                    frameCounts[depth] = 0
                    depth++
                }
                '}', ']' -> {
                    val expectedOpen = if (character == ']') '[' else '{'
                    if (depth == 0 || frameKinds[depth - 1] != expectedOpen) {
                        return JsonEnvelopeViolation.INVALID_NESTING
                    }
                    depth--
                }
                ',' -> if (depth > 0 && frameKinds[depth - 1] == '[') {
                    val next = frameCounts[depth - 1] + 1
                    if (next >= maxArrayElements) return JsonEnvelopeViolation.MAX_ARRAY_ELEMENTS_EXCEEDED
                    frameCounts[depth - 1] = next
                }
            }
        }
        if (quoted || depth != 0) return JsonEnvelopeViolation.INCOMPLETE_JSON
        return null
    }
}
