package com.ukkera.pos.desktop

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Platform
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.WString
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary
import java.security.MessageDigest
import java.util.Locale

/**
 * Ensures OpenJDK 17+ `WEPollSelectorImpl` / `PipeImpl` (`sun.nio.ch.UnixDomainSockets`) has a
 * short, owner-only, non-MSIX-virtualized directory for its internal `AF_UNIX` wakeup sockets on
 * Windows.
 *
 * Inside Windows MSIX packaged apps, `%LOCALAPPDATA%\Temp` (`%TEMP%` / `java.io.tmpdir`) is
 * redirected through MSIX VFS into `Packages\<PFN>\LocalCache\Local\Temp` (often 90+ bytes).
 * OpenJDK 17's `UnixDomainSockets.generateTempName()` appends `\socket_<digits>` (~28 bytes), which
 * hits MSIX VFS reparse restrictions and/or exceeds Windows `afunix.h`'s 108-byte `sun_path` limit,
 * causing `Selector.open()` (and therefore P2pKit's `NioSocketPoller` / `SocketReadiness`) to fail
 * with `IOException: Socket readiness startup failed`.
 *
 * Must be invoked before interactive desktop composition opens any `Selector` or `UnixDomainSockets`.
 */
internal object DesktopWindowsUnixSocketTmpDir {
    internal const val UNIX_DOMAIN_TMPDIR_PROPERTY: String = "jdk.net.unixdomain.tmpdir"
    internal const val SOCKET_DIR_NAME: String = ".ukkera-pos-ipc"
    internal const val DEFAULT_PROGRAM_DATA_ROOT: String = "C:\\ProgramData"
    internal const val PROGRAM_DATA_APP_DIR: String = "UkkeraPOS"
    internal const val PROGRAM_DATA_IPC_DIR: String = "ipc"

    // Windows sockaddr_un.sun_path is 108 bytes including NUL; OpenJDK appends "\socket_<up to 20 digits>" (~28 bytes).
    internal const val MAX_SAFE_TMPDIR_UTF8_BYTES: Int = 72

    private const val BUILTIN_ADMIN_SID: String = "S-1-5-32-544"
    private val WINDOWS_DRIVE_ROOT_REGEX = Regex("^[A-Za-z]:\\\\.*")
    private val PROGRAM_DATA_ROOT_REGEX = Regex("^[A-Za-z]:\\\\ProgramData$", RegexOption.IGNORE_CASE)
    private val PROGRAM_DATA_FALLBACK_REGEX =
        Regex("^[A-Za-z]:\\\\ProgramData\\\\UkkeraPOS\\\\ipc\\\\[0-9a-f]{12}$", RegexOption.IGNORE_CASE)
    private val SID_SAFE_REGEX = Regex("^S-1-\\d+(-\\d+)+$")
    private val PROTECTED_DACL_FLAGS_REGEX = Regex("^(?:P|AI|AR)+$")

    fun configure(): String? = configure(
        isWindows = Platform.isWindows(),
        existingOverride = System.getProperty(UNIX_DOMAIN_TMPDIR_PROPERTY),
        tempEnv = System.getenv("TEMP"),
        currentTmpDir = System.getProperty("java.io.tmpdir"),
        userHome = System.getProperty("user.home"),
        setProperty = { key, value -> System.setProperty(key, value) },
    )

    internal fun configure(
        isWindows: Boolean,
        existingOverride: String?,
        tempEnv: String?,
        currentTmpDir: String?,
        userHome: String?,
        setProperty: (String, String) -> Unit,
        prepareDirectory: (String) -> Boolean = ::ensureWindowsOwnerOnlyDirectory,
    ): String? {
        if (!isWindows) return null
        if (!existingOverride.isNullOrBlank()) return null
        if (!needsOverride(tempEnv, currentTmpDir)) return null
        val candidate = resolveSafeWindowsCandidate(userHome) ?: return null
        val ready = runCatching { prepareDirectory(candidate) }.getOrDefault(false)
        if (!ready) return null
        setProperty(UNIX_DOMAIN_TMPDIR_PROPERTY, candidate)
        return candidate
    }

    /**
     * OpenJDK `sun.nio.ch.UnixDomainSocketsUtil.getTempDir()` on Windows checks `jdk.net.unixdomain.tmpdir`,
     * then `System.getenv("TEMP")` (when non-null), then `java.io.tmpdir`. Trigger an override if the
     * effective temp path (or `java.io.tmpdir`) is blank, MSIX-virtualized, or exceeds
     * [MAX_SAFE_TMPDIR_UTF8_BYTES].
     */
    internal fun needsOverride(tempEnv: String?, currentTmpDir: String?): Boolean {
        val effective = if (tempEnv != null) tempEnv.trim() else currentTmpDir?.trim().orEmpty()
        if (needsSinglePathOverride(effective)) return true
        val prop = currentTmpDir?.trim().orEmpty()
        return prop.isNotEmpty() && needsSinglePathOverride(prop)
    }

    internal fun needsSinglePathOverride(rawPath: String?): Boolean {
        val trimmed = rawPath?.trim().orEmpty()
        if (trimmed.isEmpty()) return true
        if (trimmed.toByteArray(Charsets.UTF_8).size > MAX_SAFE_TMPDIR_UTF8_BYTES) return true
        return isMsixVirtualizedPath(trimmed)
    }

    internal fun isMsixVirtualizedPath(rawPath: String): Boolean {
        val normalized = rawPath.replace('/', '\\').lowercase(Locale.ROOT)
        return "\\appdata\\local\\" in normalized ||
            normalized.endsWith("\\appdata\\local") ||
            "\\appdata\\roaming\\" in normalized ||
            normalized.endsWith("\\appdata\\roaming") ||
            "\\localcache\\" in normalized ||
            normalized.endsWith("\\localcache") ||
            "\\packages\\" in normalized ||
            normalized.endsWith("\\packages")
    }

    /**
     * Validates a Windows `user.home` string strictly without depending on the host JVM's filesystem
     * semantics so drive-root, UNC/device, traversal, MSIX-VFS, and UTF-8 length rules are enforced
     * identically on Windows and in cross-platform JVM unit tests.
     *
     * When a validated `<user.home>\.ukkera-pos-ipc` exceeds [MAX_SAFE_TMPDIR_UTF8_BYTES] (for
     * example, non-ASCII/Arabic or long Windows usernames), falls back to a short ASCII path under
     * `C:\ProgramData\UkkeraPOS\ipc\<sha256-user-prefix-12>` hardened with the exact same
     * owner-only `PROTECTED_DACL_SECURITY_INFORMATION` DACL (#857).
     */
    internal fun resolveSafeWindowsCandidate(
        userHome: String?,
        programDataRoot: String? = System.getenv("ProgramData"),
    ): String? {
        val trimmed = userHome?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        // Reject UNC (\\server\share), Win32 device paths (\\?\, \\.\), and forward-slash UNC (//server/share).
        if (trimmed.startsWith("\\\\") || trimmed.startsWith("//")) return null
        val backslash = trimmed.replace('/', '\\')
        if (!WINDOWS_DRIVE_ROOT_REGEX.matches(backslash)) return null
        if (isMsixVirtualizedPath(backslash)) return null
        if ('\u0000' in backslash) return null
        val cleaned = backslash.trimEnd('\\')
        // Must have at least one directory component under drive root (reject bare "C:").
        if (cleaned.length <= 2) return null
        val segments = cleaned.substring(3).split('\\')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) return null
        val candidate = "$cleaned\\$SOCKET_DIR_NAME"
        if (candidate.toByteArray(Charsets.UTF_8).size <= MAX_SAFE_TMPDIR_UTF8_BYTES) {
            return candidate
        }
        return resolveProgramDataFallbackCandidate(cleaned, programDataRoot)
    }

    internal fun resolveProgramDataFallbackCandidate(
        cleanedUserHome: String,
        programDataRoot: String? = System.getenv("ProgramData"),
    ): String? {
        val normalizedBase = programDataRoot
            ?.trim()
            ?.replace('/', '\\')
            ?.trimEnd('\\')
            ?.takeIf { PROGRAM_DATA_ROOT_REGEX.matches(it) }
            ?: DEFAULT_PROGRAM_DATA_ROOT
        val prefix = sha256UserPrefix12(cleanedUserHome)
        val fallback = "$normalizedBase\\$PROGRAM_DATA_APP_DIR\\$PROGRAM_DATA_IPC_DIR\\$prefix"
        return fallback.takeIf { it.toByteArray(Charsets.UTF_8).size <= MAX_SAFE_TMPDIR_UTF8_BYTES }
    }

    internal fun sha256UserPrefix12(cleanedUserHome: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(cleanedUserHome.lowercase(Locale.ROOT).toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(12)
        for (i in 0 until 6) {
            val b = digest[i].toInt() and 0xFF
            sb.append(HEX_CHARS[b ushr 4])
            sb.append(HEX_CHARS[b and 0x0F])
        }
        return sb.toString()
    }

    internal fun isProgramDataFallbackPath(candidatePath: String): Boolean {
        val normalized = candidatePath.replace('/', '\\').trimEnd('\\')
        return PROGRAM_DATA_FALLBACK_REGEX.matches(normalized)
    }

    private const val HEX_CHARS: String = "0123456789abcdef"

    /**
     * Returns every ancestor directory prefix between the drive root and [candidatePath]'s immediate
     * parent (e.g. `C:\Users\custom\cashier\.ukkera-pos-ipc` -> `["C:\Users", "C:\Users\custom",
     * "C:\Users\custom\cashier"]`) so every intermediate component can be verified non-reparse.
     */
    internal fun ancestorDirectories(candidatePath: String): List<String> {
        val cleaned = candidatePath.replace('/', '\\').trimEnd('\\')
        if (!WINDOWS_DRIVE_ROOT_REGEX.matches(cleaned) || cleaned.length <= 3) return emptyList()
        val drivePrefix = cleaned.substring(0, 2)
        val parts = cleaned.substring(3).split('\\')
        if (parts.size < 2) return emptyList()
        val result = ArrayList<String>(parts.size - 1)
        var current = drivePrefix
        for (i in 0 until parts.size - 1) {
            current = "$current\\${parts[i]}"
            result += current
        }
        return result
    }

    /**
     * Creates (atomically with `SE_DACL_PROTECTED` + `OICI` owner-only SDDL) or validates an existing
     * Windows directory via a non-following handle (`FILE_FLAG_OPEN_REPARSE_POINT`), verifying every
     * ancestor component is non-reparse and rejecting symlinks, NTFS junctions, and foreign owners
     * without a path-based TOCTOU window.
     */
    internal fun ensureWindowsOwnerOnlyDirectory(candidatePath: String): Boolean {
        if (!Platform.isWindows()) return false
        val ancestors = ancestorDirectories(candidatePath)
        if (ancestors.isEmpty()) return false
        val isFallback = isProgramDataFallbackPath(candidatePath)
        for ((index, ancestor) in ancestors.withIndex()) {
            val ok = if (isFallback && index >= 1) {
                // Create C:\ProgramData\UkkeraPOS and C:\ProgramData\UkkeraPOS\ipc if absent,
                // verifying each via non-following reparse-point check; C:\ProgramData must exist.
                WindowsUnixDirNative.ensureNonReparseDirectory(ancestor)
            } else {
                WindowsUnixDirNative.isNonReparseDirectory(ancestor)
            }
            if (!ok) return false
        }

        val userSid = WindowsUnixDirNative.currentProcessUserSid() ?: return false
        if (!SID_SAFE_REGEX.matches(userSid)) return false
        val sddl = buildOwnerOnlyDirectorySddl(userSid)
        return WindowsUnixDirNative.createAndVerifyOwnerOnlyDirectory(
            path = candidatePath,
            userSid = userSid,
            sddl = sddl,
        )
    }

    internal fun buildOwnerOnlyDirectorySddl(userSid: String): String {
        require(SID_SAFE_REGEX.matches(userSid)) { "Invalid Windows SID" }
        // O:<sid>D:P(A;OICI;FA;;;<sid>) -> owner = userSid, protected DACL, object+container inherit, FILE_ALL_ACCESS.
        return "O:${userSid}D:P(A;OICI;FA;;;${userSid})"
    }

    internal fun isAllowedExistingWindowsOwnerSid(ownerSid: String, currentUserSid: String): Boolean =
        ownerSid.equals(currentUserSid, ignoreCase = true) ||
            ownerSid.equals(BUILTIN_ADMIN_SID, ignoreCase = true)

    /**
     * Extracts the ACE section (starting at the first `(`) from a DACL SDDL string produced by
     * `ConvertSecurityDescriptorToStringSecurityDescriptorW`, which canonicalizes well-known SIDs
     * such as local Administrator (`RID 500` -> `LA`), `SY`, `LS`, `NS`.
     */
    internal fun extractCanonicalAceSection(daclSddl: String): String? {
        if (!daclSddl.startsWith("D:", ignoreCase = true)) return null
        val openParen = daclSddl.indexOf('(')
        if (openParen <= 2) return null
        val aceSection = daclSddl.substring(openParen)
        return aceSection.takeIf { it.startsWith("(A;OICI;FA;;;") && it.endsWith(")") && it.indexOf(')') == it.lastIndex }
    }

    /**
     * Verifies a Windows DACL SDDL string returned by `ConvertSecurityDescriptorToStringSecurityDescriptorW`:
     * must be protected (`P` flag set, optionally with `AI`/`AR`) and contain **exactly one** ACE
     * matching [expectedCanonicalAce] (derived by round-tripping the locally constructed SD through
     * Windows itself, so both arbitrary domain/local SIDs and well-known aliases like `LA` match
     * exactly while rejecting any extra `WD`/`BU`/`AU` or foreign SID ACEs).
     */
    internal fun isValidProtectedOwnerOnlyDaclSddl(daclSddl: String, expectedCanonicalAce: String): Boolean {
        if (!expectedCanonicalAce.startsWith("(A;OICI;FA;;;") || !expectedCanonicalAce.endsWith(")")) return false
        if (expectedCanonicalAce.indexOf(')') != expectedCanonicalAce.lastIndex) return false
        if (!daclSddl.startsWith("D:", ignoreCase = true)) return false
        val openParen = daclSddl.indexOf('(')
        if (openParen <= 2) return false
        val controlFlags = daclSddl.substring(2, openParen).uppercase(Locale.ROOT)
        // Must have SE_DACL_PROTECTED ('P'); allow only canonical protected flag tokens P, AI, AR.
        if (!controlFlags.contains('P') || !PROTECTED_DACL_FLAGS_REGEX.matches(controlFlags)) return false
        val aceSection = daclSddl.substring(openParen)
        return aceSection.equals(expectedCanonicalAce, ignoreCase = true)
    }
}

internal object WindowsUnixDirNative {
    private const val TOKEN_QUERY = 0x0008
    private const val TOKEN_USER = 1
    private const val ERROR_ALREADY_EXISTS = 183
    private const val FILE_READ_ATTRIBUTES = 0x0080
    private const val READ_CONTROL = 0x00020000
    private const val WRITE_DAC = 0x00040000
    private const val FILE_SHARE_READ = 0x00000001
    private const val FILE_SHARE_WRITE = 0x00000002
    private const val FILE_SHARE_DELETE = 0x00000004
    private const val OPEN_EXISTING = 3
    private const val FILE_FLAG_BACKUP_SEMANTICS = 0x02000000
    private const val FILE_FLAG_OPEN_REPARSE_POINT = 0x00200000
    private const val FILE_ATTRIBUTE_DIRECTORY = 0x00000010
    private const val FILE_ATTRIBUTE_REPARSE_POINT = 0x00000400
    private const val SE_FILE_OBJECT = 1
    private const val OWNER_SECURITY_INFORMATION = 0x00000001
    private const val DACL_SECURITY_INFORMATION = 0x00000004
    private const val PROTECTED_DACL_SECURITY_INFORMATION = 0x80000000.toInt()
    private const val SDDL_REVISION_1 = 1
    private val INVALID_HANDLE =
        if (Native.POINTER_SIZE == 4) Pointer.createConstant(0xFFFFFFFFL) else Pointer.createConstant(-1L)

    private val kernel: Kernel32Api by lazy {
        Native.load("kernel32", Kernel32Api::class.java)
    }
    private val advapi: Advapi32Api by lazy {
        Native.load("advapi32", Advapi32Api::class.java)
    }

    fun currentProcessUserSid(): String? {
        val tokenRef = PointerByReference()
        if (advapi.OpenProcessToken(kernel.GetCurrentProcess(), TOKEN_QUERY, tokenRef) == 0) return null
        val token = tokenRef.value ?: return null
        try {
            val needed = IntByReference()
            advapi.GetTokenInformation(token, TOKEN_USER, null, 0, needed)
            val size = needed.value
            if (size <= 0 || size > 65_536) return null
            Memory(size.toLong()).use { buf ->
                if (advapi.GetTokenInformation(token, TOKEN_USER, buf, size, needed) == 0) return null
                // TOKEN_USER starts with SID_AND_ATTRIBUTES { PSID Sid; DWORD Attributes; }
                val sidPtr = buf.getPointer(0) ?: return null
                return sidToString(sidPtr)
            }
        } finally {
            kernel.CloseHandle(token)
        }
    }

    fun isNonReparseDirectory(path: String): Boolean {
        val handle = openDirectoryHandle(path, FILE_READ_ATTRIBUTES) ?: return false
        try {
            return verifyDirectoryHandleNotReparse(handle)
        } finally {
            kernel.CloseHandle(handle)
        }
    }

    fun ensureNonReparseDirectory(path: String): Boolean {
        val created = kernel.CreateDirectoryW(WString(path), null) != 0
        if (!created && Native.getLastError() != ERROR_ALREADY_EXISTS) {
            return false
        }
        return isNonReparseDirectory(path)
    }

    fun createAndVerifyOwnerOnlyDirectory(path: String, userSid: String, sddl: String): Boolean {
        val sdRef = PointerByReference()
        if (advapi.ConvertStringSecurityDescriptorToSecurityDescriptorW(WString(sddl), SDDL_REVISION_1, sdRef, null) == 0) {
            return false
        }
        val sd = sdRef.value ?: return false
        try {
            // Round-trip our locally constructed SD through Windows to obtain the exact canonical ACE
            // representation for userSid (handling well-known aliases such as RID 500 -> LA).
            val canonicalDaclSddl = securityDescriptorToDaclSddl(sd) ?: return false
            val expectedCanonicalAce = DesktopWindowsUnixSocketTmpDir.extractCanonicalAceSection(canonicalDaclSddl)
                ?: return false

            val sa = SecurityAttributes().also {
                it.nLength = it.size()
                it.lpSecurityDescriptor = sd
                it.bInheritHandle = 0
                it.write()
            }
            val created = kernel.CreateDirectoryW(WString(path), sa) != 0
            if (!created && Native.getLastError() != ERROR_ALREADY_EXISTS) {
                return false
            }

            // Extract DACL pointer from our SDDL descriptor so we can enforce it on the open handle.
            val daclPresent = IntByReference()
            val daclRef = PointerByReference()
            val daclDefaulted = IntByReference()
            if (advapi.GetSecurityDescriptorDacl(sd, daclPresent, daclRef, daclDefaulted) == 0 || daclPresent.value == 0) {
                return false
            }
            val desiredDacl = daclRef.value ?: return false

            val handle = openDirectoryHandle(path, READ_CONTROL or WRITE_DAC) ?: return false
            try {
                if (!verifyDirectoryHandleNotReparse(handle)) return false
                val observedOwner = readHandleOwnerSid(handle) ?: return false
                if (!DesktopWindowsUnixSocketTmpDir.isAllowedExistingWindowsOwnerSid(observedOwner, userSid)) {
                    return false
                }
                val secStatus = advapi.SetSecurityInfo(
                    handle,
                    SE_FILE_OBJECT,
                    DACL_SECURITY_INFORMATION or PROTECTED_DACL_SECURITY_INFORMATION,
                    null,
                    null,
                    desiredDacl,
                    null,
                )
                if (secStatus != 0) return false
                // Re-verify owner and protected owner-only DACL directly on the same open handle.
                return verifyHandleDacl(handle, userSid, expectedCanonicalAce)
            } finally {
                kernel.CloseHandle(handle)
            }
        } finally {
            kernel.LocalFree(sd)
        }
    }

    private fun openDirectoryHandle(path: String, access: Int): Pointer? {
        val handle = kernel.CreateFileW(
            WString(path),
            access,
            FILE_SHARE_READ or FILE_SHARE_WRITE or FILE_SHARE_DELETE,
            null,
            OPEN_EXISTING,
            FILE_FLAG_BACKUP_SEMANTICS or FILE_FLAG_OPEN_REPARSE_POINT,
            null,
        )
        return if (handle == null || handle == INVALID_HANDLE) null else handle
    }

    private fun verifyDirectoryHandleNotReparse(handle: Pointer): Boolean {
        val info = ByHandleFileInformation()
        if (kernel.GetFileInformationByHandle(handle, info) == 0) return false
        val attrs = info.dwFileAttributes
        return (attrs and FILE_ATTRIBUTE_DIRECTORY) != 0 && (attrs and FILE_ATTRIBUTE_REPARSE_POINT) == 0
    }

    private fun readHandleOwnerSid(handle: Pointer): String? {
        val ownerRef = PointerByReference()
        val sdRef = PointerByReference()
        val status = advapi.GetSecurityInfo(
            handle,
            SE_FILE_OBJECT,
            OWNER_SECURITY_INFORMATION,
            ownerRef,
            null,
            null,
            null,
            sdRef,
        )
        if (status != 0) return null
        val sd = sdRef.value ?: return null
        try {
            val ownerSid = ownerRef.value ?: return null
            return sidToString(ownerSid)
        } finally {
            kernel.LocalFree(sd)
        }
    }

    private fun verifyHandleDacl(handle: Pointer, expectedUserSid: String, expectedCanonicalAce: String): Boolean {
        val ownerRef = PointerByReference()
        val sdRef = PointerByReference()
        val status = advapi.GetSecurityInfo(
            handle,
            SE_FILE_OBJECT,
            OWNER_SECURITY_INFORMATION or DACL_SECURITY_INFORMATION,
            ownerRef,
            null,
            null,
            null,
            sdRef,
        )
        if (status != 0) return false
        val sd = sdRef.value ?: return false
        try {
            val ownerSid = ownerRef.value?.let(::sidToString) ?: return false
            if (!DesktopWindowsUnixSocketTmpDir.isAllowedExistingWindowsOwnerSid(ownerSid, expectedUserSid)) {
                return false
            }
            val daclSddl = securityDescriptorToDaclSddl(sd) ?: return false
            return DesktopWindowsUnixSocketTmpDir.isValidProtectedOwnerOnlyDaclSddl(daclSddl, expectedCanonicalAce)
        } finally {
            kernel.LocalFree(sd)
        }
    }

    private fun securityDescriptorToDaclSddl(sd: Pointer): String? {
        val sddlTextRef = PointerByReference()
        if (advapi.ConvertSecurityDescriptorToStringSecurityDescriptorW(
                sd,
                SDDL_REVISION_1,
                DACL_SECURITY_INFORMATION,
                sddlTextRef,
                null,
            ) == 0
        ) {
            return null
        }
        val textPtr = sddlTextRef.value ?: return null
        try {
            return textPtr.getWideString(0)
        } finally {
            kernel.LocalFree(textPtr)
        }
    }

    private fun sidToString(sidPtr: Pointer): String? {
        val textRef = PointerByReference()
        if (advapi.ConvertSidToStringSidW(sidPtr, textRef) == 0) return null
        val textPtr = textRef.value ?: return null
        try {
            return textPtr.getWideString(0)
        } finally {
            kernel.LocalFree(textPtr)
        }
    }

    @Structure.FieldOrder("nLength", "lpSecurityDescriptor", "bInheritHandle")
    class SecurityAttributes : Structure() {
        @JvmField var nLength: Int = 0
        @JvmField var lpSecurityDescriptor: Pointer? = null
        @JvmField var bInheritHandle: Int = 0
    }

    @Structure.FieldOrder(
        "dwFileAttributes",
        "ftCreationTimeLow",
        "ftCreationTimeHigh",
        "ftLastAccessTimeLow",
        "ftLastAccessTimeHigh",
        "ftLastWriteTimeLow",
        "ftLastWriteTimeHigh",
        "dwVolumeSerialNumber",
        "nFileSizeHigh",
        "nFileSizeLow",
        "nNumberOfLinks",
        "nFileIndexHigh",
        "nFileIndexLow",
    )
    class ByHandleFileInformation : Structure() {
        @JvmField var dwFileAttributes: Int = 0
        @JvmField var ftCreationTimeLow: Int = 0
        @JvmField var ftCreationTimeHigh: Int = 0
        @JvmField var ftLastAccessTimeLow: Int = 0
        @JvmField var ftLastAccessTimeHigh: Int = 0
        @JvmField var ftLastWriteTimeLow: Int = 0
        @JvmField var ftLastWriteTimeHigh: Int = 0
        @JvmField var dwVolumeSerialNumber: Int = 0
        @JvmField var nFileSizeHigh: Int = 0
        @JvmField var nFileSizeLow: Int = 0
        @JvmField var nNumberOfLinks: Int = 0
        @JvmField var nFileIndexHigh: Int = 0
        @JvmField var nFileIndexLow: Int = 0
    }

    private interface Kernel32Api : StdCallLibrary {
        fun GetCurrentProcess(): Pointer
        fun CloseHandle(handle: Pointer): Int
        fun LocalFree(memory: Pointer): Pointer?
        fun CreateDirectoryW(path: WString, securityAttributes: SecurityAttributes?): Int
        fun CreateFileW(
            path: WString,
            desiredAccess: Int,
            shareMode: Int,
            securityAttributes: Pointer?,
            creationDisposition: Int,
            flagsAndAttributes: Int,
            templateFile: Pointer?,
        ): Pointer?
        fun GetFileInformationByHandle(handle: Pointer, info: ByHandleFileInformation): Int
    }

    private interface Advapi32Api : StdCallLibrary {
        fun OpenProcessToken(processHandle: Pointer, desiredAccess: Int, tokenHandle: PointerByReference): Int
        fun GetTokenInformation(
            tokenHandle: Pointer,
            tokenInformationClass: Int,
            tokenInformation: Pointer?,
            tokenInformationLength: Int,
            returnLength: IntByReference,
        ): Int
        fun ConvertSidToStringSidW(sid: Pointer, stringSid: PointerByReference): Int
        fun ConvertStringSecurityDescriptorToSecurityDescriptorW(
            stringSecurityDescriptor: WString,
            stringSDRevision: Int,
            securityDescriptor: PointerByReference,
            securityDescriptorSize: IntByReference?,
        ): Int
        fun ConvertSecurityDescriptorToStringSecurityDescriptorW(
            securityDescriptor: Pointer,
            requestedStringSDRevision: Int,
            securityInformation: Int,
            stringSecurityDescriptor: PointerByReference,
            stringSecurityDescriptorLen: IntByReference?,
        ): Int
        fun GetSecurityDescriptorDacl(
            securityDescriptor: Pointer,
            daclPresent: IntByReference,
            dacl: PointerByReference,
            daclDefaulted: IntByReference,
        ): Int
        fun GetSecurityInfo(
            handle: Pointer,
            objectType: Int,
            securityInfo: Int,
            owner: PointerByReference?,
            group: PointerByReference?,
            dacl: PointerByReference?,
            sacl: PointerByReference?,
            securityDescriptor: PointerByReference,
        ): Int
        fun SetSecurityInfo(
            handle: Pointer,
            objectType: Int,
            securityInfo: Int,
            owner: Pointer?,
            group: Pointer?,
            dacl: Pointer?,
            sacl: Pointer?,
        ): Int
    }
}
