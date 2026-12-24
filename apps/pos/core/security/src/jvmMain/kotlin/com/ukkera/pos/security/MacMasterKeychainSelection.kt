package com.ukkera.pos.security

import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLong
import com.sun.jna.Platform
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import dev.p2pkit.core.security.JvmSecureIdentityStore
import java.util.UUID

/**
 * Keychain backend selected for the macOS Master service.
 *
 * - [DATA_PROTECTION]: Apple Data Protection Keychain (`kSecUseDataProtectionKeychain = true`),
 *   used automatically whenever the signed macOS binary carries a valid Keychain entitlement
 *   for both Data Protection reads and permanent P-256 key creation.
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
    private const val PROBE_P256_TAG_PREFIX = "com.ukkera.pos.entitlement.probe.p256.v1/"
    private const val CF_NUMBER_SINT32 = 3L

    private interface ProbeSecurity : Library {
        fun SecKeyCreateRandomKey(parameters: Pointer, error: PointerByReference?): Pointer?
    }

    private interface ProbeCf : Library {
        fun CFNumberCreate(allocator: Pointer?, theType: NativeLong, valuePtr: Pointer): Pointer?
        fun CFErrorGetCode(error: Pointer): NativeLong
    }

    private val probeSecurity: ProbeSecurity by lazy {
        Native.load("/System/Library/Frameworks/Security.framework/Security", ProbeSecurity::class.java)
    }

    private val probeCf: ProbeCf by lazy {
        Native.load(MacSecurityNative.core.name, ProbeCf::class.java)
    }

    /** Pure selection policy from a real Data Protection `SecItemCopyMatching` OSStatus. */
    public fun selectMode(probeStatus: Int): MacMasterKeychainMode = when (probeStatus) {
        ERR_SEC_SUCCESS, ERR_SEC_ITEM_NOT_FOUND -> MacMasterKeychainMode.DATA_PROTECTION
        ERR_SEC_MISSING_ENTITLEMENT -> MacMasterKeychainMode.LOGIN_KEYCHAIN
        else -> error("macOS Data Protection Keychain entitlement probe failed ($probeStatus)")
    }

    /**
     * Pure selection policy combining both the Data Protection read probe (`SecItemCopyMatching`)
     * and the permanent P-256 key-creation probe (`SecKeyCreateRandomKey`). On macOS 15/26, a
     * Developer-ID-signed binary without an embedded provisioning profile can observe `-25300`
     * (`errSecItemNotFound`) on read while permanent key generation fails with `-34018`
     * (`errSecMissingEntitlement`). Locked/denied/unknown errors always fail closed.
     */
    public fun selectMode(readStatus: Int, keyCreateStatus: Int): MacMasterKeychainMode {
        if (readStatus == ERR_SEC_MISSING_ENTITLEMENT) return MacMasterKeychainMode.LOGIN_KEYCHAIN
        if (readStatus != ERR_SEC_SUCCESS && readStatus != ERR_SEC_ITEM_NOT_FOUND) {
            error("macOS Data Protection Keychain entitlement probe failed ($readStatus)")
        }
        return when (keyCreateStatus) {
            ERR_SEC_SUCCESS -> MacMasterKeychainMode.DATA_PROTECTION
            ERR_SEC_MISSING_ENTITLEMENT -> MacMasterKeychainMode.LOGIN_KEYCHAIN
            else -> error("macOS Data Protection Keychain permanent P-256 probe failed ($keyCreateStatus)")
        }
    }

    @Volatile
    private var cachedProbeMode: MacMasterKeychainMode? = null

    /** Probes the running macOS process's actual Data Protection Keychain entitlement (cached per process). */
    public fun probeMode(): MacMasterKeychainMode {
        check(Platform.isMac() && Native.POINTER_SIZE == 8) { "64-bit macOS is required" }
        cachedProbeMode?.let { return it }
        val readStatus = probeDataProtectionStatus()
        val observed = if (readStatus != ERR_SEC_SUCCESS && readStatus != ERR_SEC_ITEM_NOT_FOUND) {
            selectMode(readStatus)
        } else {
            val keyCreateStatus = probeDataProtectionKeyCreateStatus()
            selectMode(readStatus, keyCreateStatus)
        }
        cachedProbeMode = observed
        return observed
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

    private fun probeDataProtectionKeyCreateStatus(): Int {
        val tag = "$PROBE_P256_TAG_PREFIX${UUID.randomUUID()}".toByteArray(Charsets.US_ASCII)
        val params: Pointer = checkNotNull(
            MacSecurityNative.cf.CFDictionaryCreateMutable(
                null,
                NativeLong(0),
                MacSecurityNative.core.getGlobalVariableAddress("kCFTypeDictionaryKeyCallBacks"),
                MacSecurityNative.core.getGlobalVariableAddress("kCFTypeDictionaryValueCallBacks"),
            ),
        )
        val privateAttrs: Pointer = checkNotNull(
            MacSecurityNative.cf.CFDictionaryCreateMutable(
                null,
                NativeLong(0),
                MacSecurityNative.core.getGlobalVariableAddress("kCFTypeDictionaryKeyCallBacks"),
                MacSecurityNative.core.getGlobalVariableAddress("kCFTypeDictionaryValueCallBacks"),
            ),
        )
        val owned = mutableListOf<Pointer>()
        val errorRef = PointerByReference()
        var generated: Pointer? = null
        try {
            fun put(dict: Pointer, key: String, value: Pointer) {
                MacSecurityNative.cf.CFDictionarySetValue(dict, MacSecurityNative.constant(key), value)
            }
            fun putNumber(dict: Pointer, key: String, value: Int) {
                Memory(4).use { mem ->
                    mem.setInt(0, value)
                    val num = checkNotNull(probeCf.CFNumberCreate(null, NativeLong(CF_NUMBER_SINT32), mem))
                    owned += num
                    put(dict, key, num)
                }
            }
            fun putData(dict: Pointer, key: String, value: ByteArray) {
                Memory(maxOf(1, value.size).toLong()).use { mem ->
                    if (value.isNotEmpty()) mem.write(0, value, 0, value.size)
                    try {
                        val data = checkNotNull(MacSecurityNative.cf.CFDataCreate(null, mem, NativeLong(value.size.toLong())))
                        owned += data
                        put(dict, key, data)
                    } finally {
                        mem.clear()
                    }
                }
            }
            put(params, "kSecAttrKeyType", MacSecurityNative.constant("kSecAttrKeyTypeECSECPrimeRandom"))
            putNumber(params, "kSecAttrKeySizeInBits", 256)
            put(params, "kSecUseDataProtectionKeychain", MacSecurityNative.constant("kCFBooleanTrue", core = true))
            put(params, "kSecAttrSynchronizable", MacSecurityNative.constant("kCFBooleanFalse", core = true))
            put(params, "kSecUseAuthenticationUI", MacSecurityNative.constant("kSecUseAuthenticationUIFail"))

            put(privateAttrs, "kSecAttrIsPermanent", MacSecurityNative.constant("kCFBooleanTrue", core = true))
            putData(privateAttrs, "kSecAttrApplicationTag", tag)
            put(privateAttrs, "kSecAttrAccessible", MacSecurityNative.constant("kSecAttrAccessibleWhenUnlockedThisDeviceOnly"))
            put(privateAttrs, "kSecAttrIsExtractable", MacSecurityNative.constant("kCFBooleanFalse", core = true))
            put(params, "kSecPrivateKeyAttrs", privateAttrs)

            generated = probeSecurity.SecKeyCreateRandomKey(params, errorRef)
            if (generated != null) {
                return ERR_SEC_SUCCESS
            }
            val err = errorRef.value
            return if (err != null) probeCf.CFErrorGetCode(err).toInt() else -1
        } finally {
            if (generated != null) {
                MacSecurityNative.cf.CFRelease(generated)
                deleteDataProtectionProbeKey(tag)
            }
            errorRef.value?.let(MacSecurityNative.cf::CFRelease)
            owned.forEach(MacSecurityNative.cf::CFRelease)
            MacSecurityNative.cf.CFRelease(privateAttrs)
            MacSecurityNative.cf.CFRelease(params)
            tag.fill(0)
        }
    }

    private fun deleteDataProtectionProbeKey(tag: ByteArray) {
        val query: Pointer = checkNotNull(
            MacSecurityNative.cf.CFDictionaryCreateMutable(
                null,
                NativeLong(0),
                MacSecurityNative.core.getGlobalVariableAddress("kCFTypeDictionaryKeyCallBacks"),
                MacSecurityNative.core.getGlobalVariableAddress("kCFTypeDictionaryValueCallBacks"),
            ),
        )
        var tagData: Pointer? = null
        try {
            MacSecurityNative.cf.CFDictionarySetValue(
                query,
                MacSecurityNative.constant("kSecClass"),
                MacSecurityNative.constant("kSecClassKey"),
            )
            MacSecurityNative.cf.CFDictionarySetValue(
                query,
                MacSecurityNative.constant("kSecAttrKeyClass"),
                MacSecurityNative.constant("kSecAttrKeyClassPrivate"),
            )
            Memory(maxOf(1, tag.size).toLong()).use { mem ->
                if (tag.isNotEmpty()) mem.write(0, tag, 0, tag.size)
                try {
                    tagData = checkNotNull(MacSecurityNative.cf.CFDataCreate(null, mem, NativeLong(tag.size.toLong())))
                } finally {
                    mem.clear()
                }
            }
            MacSecurityNative.cf.CFDictionarySetValue(
                query,
                MacSecurityNative.constant("kSecAttrApplicationTag"),
                checkNotNull(tagData),
            )
            MacSecurityNative.cf.CFDictionarySetValue(
                query,
                MacSecurityNative.constant("kSecUseDataProtectionKeychain"),
                MacSecurityNative.constant("kCFBooleanTrue", core = true),
            )
            MacSecurityNative.cf.CFDictionarySetValue(
                query,
                MacSecurityNative.constant("kSecAttrSynchronizable"),
                MacSecurityNative.constant("kCFBooleanFalse", core = true),
            )
            MacSecurityNative.cf.CFDictionarySetValue(
                query,
                MacSecurityNative.constant("kSecUseAuthenticationUI"),
                MacSecurityNative.constant("kSecUseAuthenticationUIFail"),
            )
            MacSecurityNative.security.SecItemDelete(query)
        } finally {
            tagData?.let(MacSecurityNative.cf::CFRelease)
            MacSecurityNative.cf.CFRelease(query)
        }
    }
}
