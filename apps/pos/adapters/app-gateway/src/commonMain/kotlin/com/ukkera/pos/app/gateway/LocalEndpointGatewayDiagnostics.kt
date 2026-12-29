package com.ukkera.pos.app.gateway

import com.ukkera.pos.diagnostics.PosDiag

/**
 * Uniform diagnostic reporter for exception-to-unavailable conversions inside `LocalEndpoint*Gateway`.
 * Never logs secrets, credentials, or dynamic user inputs; preserves the originating throwable class
 * and sanitized message so VPS logs never have silent gateway failures.
 */
internal fun logGatewayException(
    component: String,
    operation: String,
    error: Exception,
    fields: Map<String, String> = emptyMap(),
) {
    PosDiag.warn(
        component = component,
        event = "${operation}_failed",
        fields = fields,
        error = error,
    )
}
