package com.ukkera.pos.desktop

import com.ukkera.pos.security.SelfOwnedWindowsPackagedServiceIdentityV2
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/**
 * Fixed packaged-service identity this desktop build declares. Expected DATA only: the running
 * service's process token is the authoritative observation.
 */
class DesktopWindowsServiceIdentity private constructor(
    val packageIdentity: DesktopWindowsPackageIdentity,
    val serviceName: String,
    val accountSid: String,
) {
    val isTestIdentity: Boolean get() = this == TEST

    fun target(): SelfOwnedWindowsPackagedServiceIdentityV2 {
        val app = packageIdentity.target()
        return SelfOwnedWindowsPackagedServiceIdentityV2(app.packageFamilyName, app.applicationUserModelId,
            serviceSid(serviceName), accountSid)
    }

    override fun equals(other: Any?): Boolean = other is DesktopWindowsServiceIdentity &&
        packageIdentity == other.packageIdentity && serviceName == other.serviceName && accountSid == other.accountSid

    override fun hashCode(): Int = 31 * (31 * packageIdentity.hashCode() + serviceName.hashCode()) + accountSid.hashCode()

    companion object {
        internal const val PROP_SERVICE_NAME = "ukkera.windows.serviceName"
        internal const val PROP_ACCOUNT_SID = "ukkera.windows.accountSid"
        private const val LOCAL_SERVICE_SID = "S-1-5-19"
        private val SID_PATTERN = Regex("S-1-[0-9]+(?:-[0-9]+)+")
        private val SERVICE_NAME_PATTERN = Regex("[A-Za-z0-9._-]{1,256}")

        /** LocalService account (S-1-5-19) running the test Master service. */
        val TEST = DesktopWindowsServiceIdentity(DesktopWindowsPackageIdentity.TEST, "UkkeraPOSTestMaster", LOCAL_SERVICE_SID)

        /**
         * Resolves the build-injected Windows packaged service identity. Any custom package
         * identity requires an explicit serviceName, and service properties cannot be set without
         * explicit package properties. Only when all properties are unset (`null`) does it fall
         * back to [TEST].
         */
        fun current(propertyLookup: (String) -> String? = System::getProperty): DesktopWindowsServiceIdentity {
            val anyPackagePropSet =
                propertyLookup(DesktopWindowsPackageIdentity.PROP_PACKAGE_NAME) != null ||
                    propertyLookup(DesktopWindowsPackageIdentity.PROP_PUBLISHER) != null ||
                    propertyLookup(DesktopWindowsPackageIdentity.PROP_APPLICATION_ID) != null
            val rawServiceProp = propertyLookup(PROP_SERVICE_NAME)
            val rawSidProp = propertyLookup(PROP_ACCOUNT_SID)
            val pkg = DesktopWindowsPackageIdentity.current(propertyLookup)
            if (!anyPackagePropSet && rawServiceProp == null && rawSidProp == null) return TEST
            require(anyPackagePropSet) {
                "Windows service override requires explicit Windows package identity properties"
            }
            val rawService = rawServiceProp?.trim().orEmpty()
            require(SERVICE_NAME_PATTERN.matches(rawService)) {
                "Invalid or missing Windows serviceName override"
            }
            val sid = if (rawSidProp == null) {
                LOCAL_SERVICE_SID
            } else {
                val trimmed = rawSidProp.trim()
                require(trimmed.isNotEmpty() && SID_PATTERN.matches(trimmed)) {
                    "Invalid Windows service accountSid override"
                }
                trimmed
            }
            return DesktopWindowsServiceIdentity(pkg, rawService, sid).also { it.target() }
        }

        /** Documented per-service SID: S-1-5-80 plus SHA-1(UTF-16LE(uppercase name)) as five uint32. */
        fun serviceSid(name: String): String {
            require(name.length in 1..256 && name.none { it == '/' || it == '\\' || it.isISOControl() })
            val digest = MessageDigest.getInstance("SHA-1").digest(name.uppercase().toByteArray(Charsets.UTF_16LE))
            val words = ByteBuffer.wrap(digest).order(ByteOrder.LITTLE_ENDIAN)
            return "S-1-5-80-" + (0 until 5).joinToString("-") { (words.int.toLong() and 0xffffffffL).toString() }
        }
    }
}
