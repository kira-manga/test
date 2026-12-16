package com.ukkera.pos.security

import com.sun.jna.Native
import com.sun.jna.NativeLong
import com.sun.jna.Platform
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import dev.p2pkit.core.security.JvmSecureIdentityStore

/**
 * Keychain backend selected for the macOS Master service.
 *
 * - [DATA_PROTECTION]: Apple Data Protection Keychain (`kSecUseDataProtectionKeychain = true`),
 *   used automatically whenever the signed macOS binary carries a valid Keychain entitlement.
 * - [LOGIN_KEYCHAIN]: macOS file-based login Keychain (`kSecUseDataProtectionKeychain = false`,
 *   non-extractable P-256 keys, login-encrypted store), used only when the Data Protection probe
 *   specifically observes `errSecMissingEntitlement` (`-34018`) on unprovisioned/test/pilot builds.
 */
public enum class MacMasterKeychainMode {
    DATA_PROTECTION,
    LOGIN_KEYCHAIN,
}

/**
 * Deterministic macOS Master Keychain selection. Never falls back on locked Keychain, denied
 * authorization, or unknown native errors — only on observed `errSecMissingEntitlement` (`-34018`).
 */
public object MacMasterKeychainSelection {
    internal const val ERR_SEC_SUCCESS: Int = 0
    internal const val ERR_SEC_ITEM_NOT_FOUND: Int = -25300
    internal const val ERR_SEC_MISSING_ENTITLEMENT: Int = -34018

    private const val PROBE_SERVICE = "com.ukkera.pos.sdk.identity.v1"
    private const val PROBE_ACCOUNT = "com.ukkera.pos.entitlement.probe.v1"

    /** Pure selection policy from a real Data Protection `SecItemCopyMatching` OSStatus. */
    public fun selectMode(probeStatus: Int): MacMasterKeychainMode = when (probeStatus) {
        ERR_SEC_SUCCESS, ERR_SEC_ITEM_NOT_FOUND -> MacMasterKeychainMode.DATA_PROTECTION
        ERR_SEC_MISSING_ENTITLEMENT -> MacMasterKeychainMode.LOGIN_KEYCHAIN
        else -> error("macOS Data Protection Keychain entitlement probe failed ($probeStatus)")
    }

    /** Probes the running macOS process's actual Data Protection Keychain entitlement. */
    public fun probeMode(): MacMasterKeychainMode {
        check(Platform.isMac() && Native.POINTER_SIZE == 8) { "64-bit macOS is required" }
        return selectMode(probeDataProtectionStatus())
    }

    /** Opens the appropriate macOS Master SDK identity store for the observed entitlement mode. */
    public fun openIdentityStore(mode: MacMasterKeychainMode = probeMode()): JvmSecureIdentityStore = when (mode) {
        MacMasterKeychainMode.DATA_PROTECTION -> MacKeychainSecureIdentityStore.open()
        MacMasterKeychainMode.LOGIN_KEYCHAIN -> MacLoginKeychainSecureIdentityStore.openMaster()
    }

    private fun probeDataProtectionStatus(): Int {
        val dict: Pointer = checkNotNull(
            MacSecurityNative.cf.CFDictionaryCreateMutable(
                null,
                NativeLong(0),
                MacSecurityNative.core.getGlobalVariableAddress("kCFTypeDictionaryKeyCallBacks"),
                MacSecurityNative.core.getGlobalVariableAddress("kCFTypeDictionaryValueCallBacks"),
            ),
        )
        val owned = mutableListOf<Pointer>()
        val result = PointerByReference()
        try {
            fun put(key: String, value: Pointer) {
                MacSecurityNative.cf.CFDictionarySetValue(dict, MacSecurityNative.constant(key), value)
            }
            fun putText(key: String, value: String) {
                val bytes = value.toByteArray(Charsets.UTF_8)
                val str = checkNotNull(
                    MacSecurityNative.cf.CFStringCreateWithBytes(
                        null,
                        bytes,
                        NativeLong(bytes.size.toLong()),
                        0x08000100,
                        0,
                    ),
                )
                owned += str
                put(key, str)
            }
            put("kSecClass", MacSecurityNative.constant("kSecClassGenericPassword"))
            putText("kSecAttrService", PROBE_SERVICE)
            putText("kSecAttrAccount", PROBE_ACCOUNT)
            put("kSecUseDataProtectionKeychain", MacSecurityNative.constant("kCFBooleanTrue", core = true))
            put("kSecAttrSynchronizable", MacSecurityNative.constant("kCFBooleanFalse", core = true))
            put("kSecUseAuthenticationUI", MacSecurityNative.constant("kSecUseAuthenticationUIFail"))
            put("kSecMatchLimit", MacSecurityNative.constant("kSecMatchLimitOne"))
            return MacSecurityNative.security.SecItemCopyMatching(dict, result)
        } finally {
            result.value?.let(MacSecurityNative.cf::CFRelease)
            owned.forEach(MacSecurityNative.cf::CFRelease)
            MacSecurityNative.cf.CFRelease(dict)
        }
    }
}
