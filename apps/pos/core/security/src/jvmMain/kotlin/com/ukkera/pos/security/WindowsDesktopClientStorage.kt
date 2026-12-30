package com.ukkera.pos.security

import com.sun.jna.Platform
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.PointerByReference
import com.ukkera.pos.diagnostics.PosDiag
import java.nio.file.Path

/** Native facts of one existing Windows file or directory (DATA; observed through a non-following handle). */
public class WindowsEntryObservation internal constructor(
    public val volumeSerial: Long,
    public val fileId: String,
    public val links: Int,
    public val size: Long,
    public val lastWrite: Long,
    public val directory: Boolean,
    public val ownerSid: String,
)

/** Packaged-app file observations for desktop client journals. */
public object WindowsDesktopFiles {
    public fun observe(path: Path): WindowsEntryObservation = WindowsOriginalNative.observeEntryFacts(path.toAbsolutePath().toString())
    /** Process-token user SID of the exact packaged app (no impersonation). */
    public fun currentUserSid(expected: SelfOwnedWindowsPackagedAppIdentityV2): String = WindowsClientTargetKey.requirePackagedUser(expected)
    /** NTFS volume UUID of an existing directory, observed natively. */
    public fun volumeUuid(directory: Path): String {
        val support = WindowsOriginalNative.openSupportDirectory(directory)
        try { return support.volumeUuid } finally { support.handle.closeConfirmed() }
    }
}

/**
 * Per-user CNG custody of desktop client journal keys inside the packaged app (owner decision: no
 * Client service). Data keys are persisted non-exportable AES-256 keys used for AES-GCM; anti-rollback
 * heads are zero-use persisted keys created/deleted by exact name. Every operation re-observes the
 * exact packaged identity and refuses impersonation. Key bytes never leave CNG.
 */
public class WindowsClientJournalKeyStore private constructor(private val expected: SelfOwnedWindowsPackagedAppIdentityV2) {
    public fun keyNames(prefix: String): List<String> = withProvider { provider ->
        val found = ArrayList<String>()
        val state = PointerByReference()
        try {
            var count = 0
            while (true) {
                val name = PointerByReference()
                val status = WindowsOriginalCng.api.NCryptEnumKeys(provider, null, name, state, WindowsOriginalCng.SILENT)
                if (status == NTE_NO_MORE_ITEMS) break
                status.checkCngLogged("NCryptEnumKeys")
                val buffer = checkNotNull(name.value)
                try {
                    check(++count <= 65_536)
                    val text = checkNotNull(buffer.getPointer(0)).getWideString(0)
                    fromCngKeyName(text)?.takeIf { it.startsWith(prefix) }?.let(found::add)
                } finally { WindowsOriginalCng.api.NCryptFreeBuffer(buffer) }
            }
        } finally { state.value?.let { WindowsOriginalCng.api.NCryptFreeBuffer(it) } }
        found
    }

    public fun keyExists(name: String): Boolean = withProvider { provider ->
        val cngName = toCngKeyName(name)
        val output = PointerByReference()
        when (val status = WindowsOriginalCng.api.NCryptOpenKey(provider, output, WString(cngName), 0, WindowsOriginalCng.SILENT)) {
            0 -> { WindowsOriginalCng.api.NCryptFreeObject(checkNotNull(output.value)).checkCngLogged("NCryptFreeObject"); true }
            NTE_BAD_KEYSET -> false
            else -> { status.checkCngLogged("NCryptOpenKey"); false }
        }
    }

    /** Creates a new persisted key; an existing name is never overwritten. */
    public fun createKey(name: String): Unit = withProvider { provider ->
        val cngName = toCngKeyName(name)
        val user = WindowsClientTargetKey.requirePackagedUser(expected)
        val output = PointerByReference()
        WindowsOriginalCng.api.NCryptCreatePersistedKey(provider, output, WString("AES"), WString(cngName), 0, 0)
            .checkCngLogged("NCryptCreatePersistedKey")
        val key = checkNotNull(output.value)
        try {
            WindowsOriginalCng.setInt(key, "Length", 256)
            WindowsOriginalCng.setInt(key, "Export Policy", 0)
            WindowsOriginalCng.setInt(key, "Key Usage", 1)
            WindowsOriginalCng.setPrivateSecurity(key, user, user)
            WindowsOriginalCng.api.NCryptFinalizeKey(key, WindowsOriginalCng.SILENT).checkCngLogged("NCryptFinalizeKey")
        } finally { WindowsOriginalCng.api.NCryptFreeObject(key).checkCngLogged("NCryptFreeObject") }
    }

    public fun deleteKey(name: String): Unit = withProvider { provider ->
        val cngName = toCngKeyName(name)
        val output = PointerByReference()
        WindowsOriginalCng.api.NCryptOpenKey(provider, output, WString(cngName), 0, WindowsOriginalCng.SILENT)
            .checkCngLogged("NCryptOpenKey")
        val key = checkNotNull(output.value)
        // NCryptDeleteKey frees the handle on success; on failure the handle is still ours.
        val status = WindowsOriginalCng.api.NCryptDeleteKey(key, WindowsOriginalCng.SILENT)
        if (status != 0) { WindowsOriginalCng.api.NCryptFreeObject(key); status.checkCngLogged("NCryptDeleteKey") }
    }

    /** Fixed policy observation; anything else is refused. */
    public fun inspectKey(name: String): String = withKey(name) { key -> requirePolicy(key); POLICY }

    public fun encrypt(name: String, aad: ByteArray, plaintext: ByteArray): Pair<ByteArray, ByteArray> {
        val nonce = JvmP256Primitives.randomBytes(12)
        return withKey(name) { key ->
            requirePolicy(key); setGcm(key)
            nonce.copyOf() to WindowsSelfOwnedStorageKey.crypt(key, false, nonce, aad, plaintext)
        }.also { nonce.fill(0) }
    }

    public fun decrypt(name: String, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray = withKey(name) { key ->
        requirePolicy(key); setGcm(key)
        WindowsSelfOwnedStorageKey.crypt(key, true, nonce, aad, ciphertext)
    }

    private fun requirePolicy(key: Pointer) {
        val user = WindowsClientTargetKey.requirePackagedUser(expected)
        check(WindowsOriginalCng.stringProperty(key, "Algorithm Name") == "AES" &&
            WindowsOriginalCng.intProperty(key, "Length") == 256 &&
            WindowsOriginalCng.intProperty(key, "Export Policy") == 0 &&
            WindowsOriginalCng.intProperty(key, "Key Usage") == 1) { "Client journal key policy differs" }
        WindowsOriginalCng.requirePrivateSecurity(key, user, user)
    }

    private fun setGcm(key: Pointer) {
        val bytes = "ChainingModeGCM\u0000".toByteArray(Charsets.UTF_16LE)
        com.sun.jna.Memory(bytes.size.toLong()).use { memory ->
            memory.write(0, bytes, 0, bytes.size)
            WindowsOriginalCng.api.NCryptSetProperty(key, WString("Chaining Mode"), memory, bytes.size, 0)
                .checkCngLogged("NCryptSetProperty")
        }
    }

    private fun <T> withKey(name: String, body: (Pointer) -> T): T = withProvider { provider ->
        val cngName = toCngKeyName(name)
        val output = PointerByReference()
        WindowsOriginalCng.api.NCryptOpenKey(provider, output, WString(cngName), 0, WindowsOriginalCng.SILENT)
            .checkCngLogged("NCryptOpenKey")
        val key = checkNotNull(output.value)
        try { body(key) } finally { WindowsOriginalCng.api.NCryptFreeObject(key).checkCngLogged("NCryptFreeObject") }
    }

    private fun <T> withProvider(body: (Pointer) -> T): T {
        check(Platform.isWindows()) { "Windows is required" }
        WindowsClientTargetKey.requirePackagedUser(expected)
        return WindowsOriginalCng.withValidatedProvider(SelfOwnedKeyProtectionV1.OS_ISOLATED, body)
    }

    public companion object {
        private const val NAMESPACE = "ukkera.pos.client-journal.v1:"
        private const val POLICY = "AES256-GCM-NONEXPORTABLE-USER-KSP"
        private const val NTE_BAD_KEYSET = 0x80090016.toInt()
        private const val NTE_NO_MORE_ITEMS = 0x8009002A.toInt()

        // Ordered longest-first for bijective prefix compression into slash-free Windows CNG aliases.
        private val CNG_PREFIX_MAP: List<Pair<String, String>> = listOf(
            "com.ukkera.pos.desktop-master.employee-intent-journal-head.training.v1/" to "b1",
            "com.ukkera.pos.desktop-master.employee-intent-journal.training.v1/" to "b2",
            "com.ukkera.pos.desktop-master.employee-intent-journal-head.v1/" to "b3",
            "com.ukkera.pos.desktop-master.employee-intent-journal.v1/" to "b4",
            "com.ukkera.pos.desktop-master.client-journal-head.training.v1/" to "b5",
            "com.ukkera.pos.desktop-master.client-journal.training.v1/" to "b6",
            "com.ukkera.pos.desktop-master.client-journal-head.v1/" to "b7",
            "com.ukkera.pos.desktop-master.client-journal.v1/" to "b8",
            "com.ukkera.pos.paired-device-actor-intent-journal-head.v1/" to "a1",
            "com.ukkera.pos.paired-device-actor-intent-journal.v1/" to "a2",
            "com.ukkera.pos.paired-device-actor-allocation-head.v1/" to "a3",
            "com.ukkera.pos.paired-device-actor-allocation.v1/" to "a4",
            "com.ukkera.pos.paired-device-credential-journal-head.v1/" to "a5",
            "com.ukkera.pos.paired-device-credential-journal.v1/" to "a6",
            "com.ukkera.pos.paired-device-actor-intent-journal-head." to "c1",
            "com.ukkera.pos.paired-device-actor-intent-journal." to "c2",
            "com.ukkera.pos.paired-device-actor-allocation-head." to "c3",
            "com.ukkera.pos.paired-device-actor-allocation." to "c4",
            "com.ukkera.pos.paired-device-credential-journal-head." to "c5",
            "com.ukkera.pos.paired-device-credential-journal." to "c6",
            "com.ukkera.pos.paired-device-" to "d1",
            "com.ukkera.pos." to "d2",
            "ukkera.rvh.v1/" to "e1",
            "ukkera.rv.v1/" to "e2",
        )
        private val CNG_CODE_TO_PREFIX: Map<String, String> = CNG_PREFIX_MAP.associate { (prefix, code) -> code to prefix }
        private val ALLOWED_CNG_CHARS: Regex = Regex("^[a-zA-Z0-9._:-]+$")

        /**
         * Bijectively encodes a logical journal key alias (which uses `/` separators) into a
         * Windows KSP-safe persisted key name containing ONLY `[a-zA-Z0-9._:-]` (zero `/` or `\`)
         * and keeping maximum head key length compact and well under Windows CNG limits.
         */
        internal fun toCngKeyName(name: String): String {
            require(name.isNotEmpty() && ':' !in name && '\\' !in name && '\u0000' !in name) {
                "Invalid client journal key alias"
            }
            val matched = CNG_PREFIX_MAP.firstOrNull { (prefix, _) -> name.startsWith(prefix) }
            val encoded = if (matched != null) {
                val (prefix, code) = matched
                "$NAMESPACE$code:${name.removePrefix(prefix).replace('/', ':')}"
            } else {
                "${NAMESPACE}r:${name.replace('/', ':')}"
            }
            require(ALLOWED_CNG_CHARS.matches(encoded)) { "Encoded CNG key alias contains unsupported characters" }
            return encoded
        }

        /** Inverse of [toCngKeyName]; returns null for non-matching or malformed CNG key names. */
        internal fun fromCngKeyName(cngName: String): String? {
            if (!cngName.startsWith(NAMESPACE)) return null
            val rest = cngName.removePrefix(NAMESPACE)
            val sep = rest.indexOf(':')
            if (sep <= 0) return null
            val code = rest.substring(0, sep)
            val body = rest.substring(sep + 1).replace(':', '/')
            if (code == "r") {
                if (body.isEmpty() || CNG_PREFIX_MAP.any { (prefix, _) -> body.startsWith(prefix) }) return null
                return body
            }
            val prefix = CNG_CODE_TO_PREFIX[code] ?: return null
            return prefix + body
        }

        private fun Int.checkCngLogged(method: String) {
            if (this != 0) {
                PosDiag.warn(
                    component = "client.journal.windows",
                    event = "cng_call_failed",
                    fields = mapOf(
                        "method" to method,
                        "hresult" to "0x${this.toUInt().toString(16).padStart(8, '0')}",
                    ),
                )
            }
            this.checkCng()
        }

        public fun open(expected: SelfOwnedWindowsPackagedAppIdentityV2): WindowsClientJournalKeyStore {
            WindowsClientTargetKey.requirePackagedUser(expected)
            return WindowsClientJournalKeyStore(expected)
        }
    }
}
