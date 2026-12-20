package com.ukkera.pos.desktop

import com.ukkera.pos.security.SelfOwnedWindowsPackagedAppIdentityV2
import java.security.MessageDigest

/**
 * Fixed MSIX identity this desktop build declares. It is expected DATA compared against the
 * operating system's actual package identity; it never substitutes for that native observation.
 */
class DesktopWindowsPackageIdentity private constructor(
    val packageName: String,
    val publisher: String,
    val applicationId: String,
) {
    val packageFamilyName: String get() = "${packageName}_${publisherId(publisher)}"
    val isTestIdentity: Boolean get() = this == TEST

    fun target(): SelfOwnedWindowsPackagedAppIdentityV2 =
        SelfOwnedWindowsPackagedAppIdentityV2(packageFamilyName, "$packageFamilyName!$applicationId")

    override fun equals(other: Any?): Boolean = other is DesktopWindowsPackageIdentity &&
        packageName == other.packageName && publisher == other.publisher && applicationId == other.applicationId

    override fun hashCode(): Int = 31 * (31 * packageName.hashCode() + publisher.hashCode()) + applicationId.hashCode()

    companion object {
        internal const val PROP_PACKAGE_NAME = "ukkera.windows.packageName"
        internal const val PROP_PUBLISHER = "ukkera.windows.publisher"
        internal const val PROP_APPLICATION_ID = "ukkera.windows.applicationId"

        /** Locally trusted self-signed test-signing identity (owner decision, 12 November 2026). */
        val TEST = DesktopWindowsPackageIdentity("Ukkera.POS.Test", "CN=Ukkera POS Test Signing", "UkkeraPOS")

        private val PACKAGE_NAME_PATTERN = Regex("[A-Za-z0-9.-]{3,50}")
        private val APPLICATION_ID_PATTERN = Regex("[A-Za-z0-9._-]{1,64}")

        /**
         * Resolves the build-injected Windows MSIX package identity. Commercial releases inject all
         * three system properties; partial, blank, or malformed overrides fail closed. Only when
         * all three properties are completely unset (`null`) does it fall back to [TEST].
         */
        fun current(propertyLookup: (String) -> String? = System::getProperty): DesktopWindowsPackageIdentity {
            val rawNameProp = propertyLookup(PROP_PACKAGE_NAME)
            val rawPublisherProp = propertyLookup(PROP_PUBLISHER)
            val rawAppIdProp = propertyLookup(PROP_APPLICATION_ID)
            if (rawNameProp == null && rawPublisherProp == null && rawAppIdProp == null) return TEST
            val rawName = rawNameProp?.trim().orEmpty()
            val rawPublisher = rawPublisherProp?.trim().orEmpty()
            val rawAppId = rawAppIdProp?.trim().orEmpty()
            require(PACKAGE_NAME_PATTERN.matches(rawName)) {
                "Invalid Windows packageName override"
            }
            require(rawPublisher.length in 3..8192 && rawPublisher.none { it.isISOControl() }) {
                "Invalid Windows publisher override"
            }
            require(APPLICATION_ID_PATTERN.matches(rawAppId)) {
                "Invalid Windows applicationId override"
            }
            return DesktopWindowsPackageIdentity(rawName, rawPublisher, rawAppId).also { it.target() }
        }

        private const val ALPHABET = "0123456789abcdefghjkmnpqrstvwxyz"

        /** Windows publisher ID: first 64 bits of SHA-256(UTF-16LE publisher), base32 in 13 symbols. */
        fun publisherId(publisher: String): String {
            require(publisher.length in 1..8192 && publisher.none { it.isISOControl() })
            val digest = MessageDigest.getInstance("SHA-256").digest(publisher.toByteArray(Charsets.UTF_16LE))
            var bits = 0L
            for (index in 0 until 8) bits = (bits shl 8) or (digest[index].toLong() and 0xff)
            // 64 bits plus one trailing zero bit form exactly 13 five-bit symbols.
            return buildString(13) {
                for (symbol in 0 until 13) {
                    val shift = 64 - 5 * (symbol + 1)
                    val value = if (shift >= 0) (bits ushr shift) and 31 else (bits shl -shift) and 31
                    append(ALPHABET[value.toInt()])
                }
            }
        }
    }
}
