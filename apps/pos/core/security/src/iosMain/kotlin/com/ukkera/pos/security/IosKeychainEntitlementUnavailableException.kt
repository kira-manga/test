package com.ukkera.pos.security

import platform.Security.errSecMissingEntitlement

/**
 * Explicit unavailable-prerequisite error raised when an iOS Keychain operation fails with Apple
 * `errSecMissingEntitlement` (`-34018`) (#440). Never treated as a silent skip or passing result.
 */
public class IosKeychainEntitlementUnavailableException(
    public val operation: String,
    public val osStatus: Int,
) : IllegalStateException(
    "UNAVAILABLE_PREREQUISITE[errSecMissingEntitlement/$osStatus]: $operation requires iOS Keychain entitlement",
)

internal fun throwIfMissingKeychainEntitlement(operation: String, status: Int) {
    if (status == errSecMissingEntitlement) {
        throw IosKeychainEntitlementUnavailableException(operation, status)
    }
}
