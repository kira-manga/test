package com.ukkera.pos.database

import kotlinx.serialization.json.Json

/**
 * Shared strict canonical JSON configuration for protected database and runtime history codecs.
 * All flags are explicitly pinned to preserve byte-exact serialization and decoding semantics.
 */
internal val CanonicalDatabaseJson: Json = Json {
    encodeDefaults = true
    explicitNulls = true
    ignoreUnknownKeys = false
    isLenient = false
    coerceInputValues = false
    allowSpecialFloatingPointValues = false
    allowStructuredMapKeys = false
    prettyPrint = false
}
