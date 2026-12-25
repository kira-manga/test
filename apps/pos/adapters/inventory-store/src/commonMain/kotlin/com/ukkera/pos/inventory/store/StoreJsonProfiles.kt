package com.ukkera.pos.inventory.store

import kotlinx.serialization.json.Json

/**
 * Canonical strict [Json] profiles shared by store codecs.
 *
 * Each profile preserves exact wire serialization semantics:
 * - [StrictExplicitNulls]: `encodeDefaults = true`, `explicitNulls = true`, strict decoding.
 * - [StrictOmitNulls]: `encodeDefaults = true`, `explicitNulls = false`, strict decoding.
 *
 * Never change the profile of an existing persisted or wire-hashed codec without an explicit
 * schema/command version bump.
 */
public object StoreJsonProfiles {
    public val StrictExplicitNulls: Json = Json {
        encodeDefaults = true
        explicitNulls = true
        ignoreUnknownKeys = false
        isLenient = false
        coerceInputValues = false
    }

    public val StrictOmitNulls: Json = Json {
        encodeDefaults = true
        explicitNulls = false
        ignoreUnknownKeys = false
        isLenient = false
        coerceInputValues = false
    }
}
