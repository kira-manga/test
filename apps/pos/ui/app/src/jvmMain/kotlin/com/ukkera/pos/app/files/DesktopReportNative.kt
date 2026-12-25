package com.ukkera.pos.app.files

import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Platform
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.WString
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.ptr.ShortByReference
import com.sun.jna.win32.StdCallLibrary
import java.nio.file.Path

/**
 * Narrow native observations for the desktop report custody profile. Every result is DATA;
 * neither an observation nor a successful call grants publication, owner, storage or employee
 * authority. Unsupported platforms and unavailable native facilities fail closed.
 */
internal object DesktopReportNative {
    /** Actual effective UID of this process, not a probe file's owner or a user-name lookup. */
    fun macEffectiveUid(): Long {
        check(Platform.isMac()) { "macOS native observation requested on another platform" }
        return Integer.toUnsignedLong(macLibC.geteuid())
    }

    /**
     * Reads the Darwin extended ACL through `acl_get_file`/`acl_get_entry`. An existing object
     * with no extended ACL yields an empty ACL (Darwin reports ENOENT from `acl_get_file` or
     * EINVAL from `acl_get_entry`); every other outcome is unavailable inspection, not "no ACL".
     * Any extended entry, allow or deny, is outside this POSIX-mode custody model.
     */
    fun macHasExtendedAcl(path: Path): Boolean {
        check(Platform.isMac()) { "macOS native observation requested on another platform" }
        val acl = macLibC.acl_get_file(path.toString(), ACL_TYPE_EXTENDED)
        if (acl == null) {
            val error = Native.getLastError()
            // Darwin reports ENOENT for an existing inode that has no extended ACL.
            if (error == ENOENT) return false
            error("macOS extended ACL read unavailable (errno $error)")
        }
        try {
            val entry = PointerByReference()
            if (macLibC.acl_get_entry(acl, ACL_FIRST_ENTRY, entry) == 0) {
                check(entry.value != null) { "macOS extended ACL entry unavailable" }
                return true
            }
            val error = Native.getLastError()
            // Darwin returns EINVAL at the end of an ACL, including an empty one.
            check(error == EINVAL) { "macOS extended ACL entry read unavailable (errno $error)" }
            return false
        } finally {
            check(macLibC.acl_free(acl) == 0) { "macOS extended ACL release failed" }
        }
    }

    /**
     * Observes the actual Win32 volume and final path of a directory. GetDriveTypeW is applied
     * to the volume path returned by GetVolumePathNameW, and the directory handle must resolve
     * to the same NTFS volume serial reported by GetVolumeInformationByHandleW. A mapped SMB
     * drive, UNC/device namespace, reparse point, removable media or non-NTFS filesystem is
     * rejected even where the JDK FileStore describes it as NTFS.
     */
    fun windowsObserveVolume(path: Path): WindowsVolumeObservation {
        check(Platform.isWindows()) { "Windows native observation requested on another platform" }
        val absolute = path.toAbsolutePath().normalize()
        val mountRoot = windowsVolumePath(absolute)
        check(Regex("^[A-Za-z]:\\\\").matches(mountRoot)) {
            "Windows report custody requires a drive-letter volume root"
        }
        val driveType = windowsKernel32.GetDriveTypeW(WString(mountRoot))
        val volumeGuid = windowsVolumeGuid(mountRoot)
        val volumeInfo = windowsVolumeInformation(mountRoot)
        rejectMappedDrive(mountRoot)
        return withWindowsHandle(absolute, directory = true, access = FILE_READ_ATTRIBUTES) { handle ->
            val byHandle = windowsFileInformation(handle)
            check(byHandle.dwFileAttributes and FILE_ATTRIBUTE_DIRECTORY != 0 &&
                byHandle.dwFileAttributes and FILE_ATTRIBUTE_REPARSE_POINT == 0) {
                "Windows report custody requires a non-reparse directory"
            }
            val finalPath = windowsFinalPath(handle)
            check(!finalPath.startsWith("\\\\?\\UNC\\", ignoreCase = true) &&
                !finalPath.startsWith("\\\\?\\GLOBALROOT", ignoreCase = true) &&
                !finalPath.startsWith("\\\\.\\", ignoreCase = true)) {
                "Windows report custody rejects network/device final paths"
            }
            val handleInfo = windowsVolumeInformationByHandle(handle)
            val handleSerial = byHandle.dwVolumeSerialNumber.toLong() and 0xffffffffL
            check(handleInfo.serial == handleSerial && volumeInfo.serial == handleSerial) {
                "Windows report custody observed an inconsistent volume identity"
            }
            check(handleInfo.fileSystem.equals("NTFS", ignoreCase = true) &&
                volumeInfo.fileSystem.equals("NTFS", ignoreCase = true)) {
                "Windows report custody requires NTFS"
            }
            WindowsVolumeObservation(
                driveType = driveType,
                fileSystem = handleInfo.fileSystem,
                volumeSerialNumber = handleSerial,
                readOnly = volumeInfo.readOnly,
                mountRoot = mountRoot,
                volumeGuid = volumeGuid,
                finalPath = finalPath,
            )
        }
    }

    /**
     * Kernel file identity from GetFileInformationByHandle: volume serial plus NTFS file index.
     * Hard links share both values, so the spool and its published link retain one identity.
     * No alternate-stream token or random custody value is a substitute for the kernel ID.
     */
    fun windowsFileIdentity(path: Path, directory: Boolean): String {
        check(Platform.isWindows()) { "Windows native observation requested on another platform" }
        return withWindowsHandle(path, directory, FILE_READ_ATTRIBUTES) { handle ->
            val info = windowsFileInformation(handle)
            val isDirectory = info.dwFileAttributes and FILE_ATTRIBUTE_DIRECTORY != 0
            check(isDirectory == directory) { "Windows report custody observed an unexpected file type" }
            check(info.dwFileAttributes and FILE_ATTRIBUTE_REPARSE_POINT == 0) {
                "Windows report custody rejects reparse-point identities"
            }
            val serial = info.dwVolumeSerialNumber.toLong() and 0xffffffffL
            val index = ((info.nFileIndexHigh.toLong() and 0xffffffffL) shl 32) or
                (info.nFileIndexLow.toLong() and 0xffffffffL)
            check(index != 0L) { "Windows report custody observed an empty kernel file index" }
            "windows:${serial.toString(16)}:${index.toString(16)}".also { check(it.length <= 256) }
        }
    }

    /**
     * Resolves the actual Win32 process token user SID via OpenProcessToken + GetTokenInformation(TokenUser).
     * Works consistently on elevated Administrator tokens, AzureAD/MSA accounts, and local accounts
     * where `System.getProperty("user.name")` or `UserPrincipalLookupService` fails or disagrees.
     */
    fun windowsCurrentUserSid(): ByteArray {
        check(Platform.isWindows()) { "Windows native observation requested on another platform" }
        val token = PointerByReference()
        check(windowsAdvapi32.OpenProcessToken(windowsKernel32.GetCurrentProcess(), TOKEN_QUERY, token) != 0) {
            "Windows report custody could not open current process token (${Native.getLastError()})"
        }
        val tokenHandle = checkNotNull(token.value)
        try {
            val required = IntByReference()
            if (windowsAdvapi32.GetTokenInformation(tokenHandle, TOKEN_USER_CLASS, null, 0, required) == 0) {
                check(Native.getLastError() == ERROR_INSUFFICIENT_BUFFER && required.value in 8..65_536) {
                    "Windows report custody token user size query failed (${Native.getLastError()})"
                }
            }
            check(required.value in 8..65_536) { "Windows report custody token user size invalid" }
            val buffer = Memory(required.value.toLong())
            try {
                check(windowsAdvapi32.GetTokenInformation(tokenHandle, TOKEN_USER_CLASS, buffer, required.value, required) != 0) {
                    "Windows report custody token user query failed (${Native.getLastError()})"
                }
                val sid = checkNotNull(buffer.getPointer(0)) { "Windows report custody token user SID absent" }
                check(windowsAdvapi32.IsValidSid(sid) != 0) { "Windows report custody token user SID invalid" }
                val length = windowsAdvapi32.GetLengthSid(sid)
                check(length in 8..1_024) { "Windows report custody token user SID length invalid" }
                return sid.getByteArray(0, length)
            } finally {
                buffer.clear()
                buffer.close()
            }
        } finally {
            check(windowsKernel32.CloseHandle(tokenHandle) != 0) { "Windows report custody token handle close failed" }
        }
    }

    /** Creates a directory atomically with an owner-only protected DACL bound to the current process token SID. */
    fun windowsCreatePrivateDirectory(path: Path, accountSid: ByteArray) {
        check(Platform.isWindows()) { "Windows native observation requested on another platform" }
        withPrivateSecurityAttributes(accountSid, directory = true) { attributes ->
            if (windowsKernel32.CreateDirectoryW(WString(windowsNativePath(path)), attributes) == 0) {
                error("Windows report custody could not create private directory (${Native.getLastError()})")
            }
        }
        windowsApplyPrivateAcl(path, directory = true, accountSid = accountSid)
    }

    /**
     * Applies an owner-only PROTECTED_DACL_SECURITY_INFORMATION DACL via Advapi32.SetSecurityInfo
     * on the open non-reparse handle, stripping all inherited %LOCALAPPDATA% ACEs and binding
     * ownership to the current process token SID (including elevated Administrator tokens).
     */
    fun windowsApplyPrivateAcl(path: Path, directory: Boolean, accountSid: ByteArray) {
        check(Platform.isWindows()) { "Windows native observation requested on another platform" }
        val sidMem = Memory(accountSid.size.toLong())
        val stringSidRef = PointerByReference()
        val descriptorRef = PointerByReference()
        try {
            sidMem.write(0, accountSid, 0, accountSid.size)
            check(windowsAdvapi32.ConvertSidToStringSidW(sidMem, stringSidRef) != 0) {
                "Windows report custody SID string conversion failed (${Native.getLastError()})"
            }
            val sidPtr = checkNotNull(stringSidRef.value)
            val sidText = sidPtr.getWideString(0)
            val flags = if (directory) "OICI" else ""
            val sddl = "D:P(A;$flags;FA;;;$sidText)"
            check(windowsAdvapi32.ConvertStringSecurityDescriptorToSecurityDescriptorW(WString(sddl), 1, descriptorRef, null) != 0) {
                "Windows report custody protected DACL creation failed (${Native.getLastError()})"
            }
            val descriptor = checkNotNull(descriptorRef.value)
            val daclPresent = IntByReference()
            val daclRef = PointerByReference()
            val daclDefaulted = IntByReference()
            check(windowsAdvapi32.GetSecurityDescriptorDacl(descriptor, daclPresent, daclRef, daclDefaulted) != 0 &&
                daclPresent.value != 0 && daclRef.value != null) {
                "Windows report custody protected DACL extraction failed"
            }
            withWindowsHandle(path, directory, FILE_READ_ATTRIBUTES or WRITE_DAC or WRITE_OWNER) { handle ->
                val info = windowsFileInformation(handle)
                val isDir = info.dwFileAttributes and FILE_ATTRIBUTE_DIRECTORY != 0
                check(isDir == directory && info.dwFileAttributes and FILE_ATTRIBUTE_REPARSE_POINT == 0) {
                    "Windows report custody refused ACL mutation on unexpected object"
                }
                val status = windowsAdvapi32.SetSecurityInfo(
                    handle,
                    SE_FILE_OBJECT,
                    OWNER_SECURITY_INFORMATION or DACL_SECURITY_INFORMATION or PROTECTED_DACL_SECURITY_INFORMATION,
                    sidMem,
                    null,
                    daclRef.value,
                    null,
                )
                check(status == 0) { "Windows report custody SetSecurityInfo failed ($status)" }
            }
        } finally {
            descriptorRef.value?.let { windowsKernel32.LocalFree(it) }
            stringSidRef.value?.let { windowsKernel32.LocalFree(it) }
            sidMem.clear()
            sidMem.close()
        }
    }

    /** Verifies owner SID and protected owner-only DACL directly via Advapi32.GetSecurityInfo. */
    fun windowsRequirePrivateOwnerAndAcl(path: Path, directory: Boolean, accountSid: ByteArray) {
        check(Platform.isWindows()) { "Windows native observation requested on another platform" }
        withWindowsHandle(path, directory, FILE_READ_ATTRIBUTES or READ_CONTROL) { handle ->
            val info = windowsFileInformation(handle)
            val isDir = info.dwFileAttributes and FILE_ATTRIBUTE_DIRECTORY != 0
            check(isDir == directory && info.dwFileAttributes and FILE_ATTRIBUTE_REPARSE_POINT == 0) {
                "Windows report custody observed unexpected object type or reparse point"
            }
            val ownerRef = PointerByReference()
            val daclRef = PointerByReference()
            val descriptorRef = PointerByReference()
            val status = windowsAdvapi32.GetSecurityInfo(
                handle,
                SE_FILE_OBJECT,
                OWNER_SECURITY_INFORMATION or DACL_SECURITY_INFORMATION,
                ownerRef,
                null,
                daclRef,
                null,
                descriptorRef,
            )
            check(status == 0) { "Windows report custody GetSecurityInfo failed ($status)" }
            val descriptor = checkNotNull(descriptorRef.value)
            val expectedSid = Memory(accountSid.size.toLong())
            try {
                expectedSid.write(0, accountSid, 0, accountSid.size)
                val actualOwner = checkNotNull(ownerRef.value) { "Windows report custody owner SID absent" }
                check(windowsAdvapi32.EqualSid(actualOwner, expectedSid) != 0) {
                    "Windows report custody owner SID mismatch"
                }
                val control = ShortByReference()
                val revision = IntByReference()
                check(windowsAdvapi32.GetSecurityDescriptorControl(descriptor, control, revision) != 0 &&
                    (control.value.toInt() and 0x1004) == 0x1004) {
                    "Windows report custody requires a protected, present DACL"
                }
                val acl = checkNotNull(daclRef.value) { "Windows report custody has a null DACL" }
                check(windowsAdvapi32.IsValidAcl(acl) != 0) { "Windows report custody DACL is invalid" }
                val count = acl.getShort(4).toInt() and 0xffff
                check(count in 1..2) { "Windows report custody DACL contains unexpected entries ($count)" }
                var appliesDirectly = false
                var hasDirectoryInherit = !directory
                repeat(count) { index ->
                    val aceRef = PointerByReference()
                    check(windowsAdvapi32.GetAce(acl, index, aceRef) != 0)
                    val ace = checkNotNull(aceRef.value)
                    val aceType = ace.getByte(0).toInt() and 0xff
                    val aceFlags = ace.getByte(1).toInt() and 0xff
                    val aceSize = ace.getShort(2).toInt() and 0xffff
                    val mask = ace.getInt(4)
                    check(aceType == 0 && (aceFlags and 0xe4) == 0 &&
                        aceSize == 8 + accountSid.size && mask == FILE_ALL_ACCESS) {
                        "Windows report custody DACL contains an unsupported grant"
                    }
                    val aceSid = ace.share(8)
                    check(windowsAdvapi32.IsValidSid(aceSid) != 0 &&
                        windowsAdvapi32.GetLengthSid(aceSid) == accountSid.size &&
                        windowsAdvapi32.EqualSid(aceSid, expectedSid) != 0) {
                        "Windows report custody DACL grants another account"
                    }
                    if ((aceFlags and INHERIT_ONLY_ACE) == 0) {
                        appliesDirectly = true
                        if (directory && (aceFlags and 0x03) == 0x03) hasDirectoryInherit = true
                    }
                }
                check(appliesDirectly && hasDirectoryInherit) {
                    "Windows report custody owner grant is incomplete"
                }
            } finally {
                expectedSid.clear()
                expectedSid.close()
                windowsKernel32.LocalFree(descriptor)
            }
        }
    }

    private fun <T> withPrivateSecurityAttributes(accountSid: ByteArray, directory: Boolean, block: (Pointer) -> T): T {
        val sidMem = Memory(accountSid.size.toLong())
        val stringSidRef = PointerByReference()
        val descriptorRef = PointerByReference()
        try {
            sidMem.write(0, accountSid, 0, accountSid.size)
            check(windowsAdvapi32.ConvertSidToStringSidW(sidMem, stringSidRef) != 0)
            val sidText = checkNotNull(stringSidRef.value).getWideString(0)
            val flags = if (directory) "OICI" else ""
            check(windowsAdvapi32.ConvertStringSecurityDescriptorToSecurityDescriptorW(
                WString("O:${sidText}D:P(A;$flags;FA;;;$sidText)"), 1, descriptorRef, null,
            ) != 0) { "Windows report custody security attributes creation failed" }
            val attrs = WindowsReportSecurityAttributes().also {
                it.length = it.size()
                it.descriptor = checkNotNull(descriptorRef.value)
                it.inheritHandle = 0
                it.write()
            }
            return block(attrs.pointer)
        } finally {
            descriptorRef.value?.let { windowsKernel32.LocalFree(it) }
            stringSidRef.value?.let { windowsKernel32.LocalFree(it) }
            sidMem.clear()
            sidMem.close()
        }
    }

    private val macLibC: MacLibC by lazy {
        Native.load(Platform.C_LIBRARY_NAME, MacLibC::class.java)
    }
    private val windowsKernel32: WindowsKernel32 by lazy {
        Native.load("kernel32", WindowsKernel32::class.java)
    }
    private val windowsAdvapi32: WindowsAdvapi32 by lazy {
        Native.load("advapi32", WindowsAdvapi32::class.java)
    }
    private val windowsMpr: WindowsMpr by lazy {
        Native.load("mpr", WindowsMpr::class.java)
    }

    private fun windowsVolumePath(path: Path): String {
        val buffer = CharArray(32_768)
        check(windowsKernel32.GetVolumePathNameW(WString(path.toString()), buffer, buffer.size) != 0) {
            "Windows report custody could not observe the volume root (${Native.getLastError()})"
        }
        return nulString(buffer)
    }

    private fun windowsVolumeGuid(mountRoot: String): String {
        val buffer = CharArray(1_024)
        check(windowsKernel32.GetVolumeNameForVolumeMountPointW(WString(mountRoot), buffer, buffer.size) != 0) {
            "Windows report custody could not observe a local volume name (${Native.getLastError()})"
        }
        return nulString(buffer).also {
            check(it.startsWith("\\\\?\\Volume{", ignoreCase = true)) {
                "Windows report custody requires a volume-GUID mount"
            }
        }
    }

    private fun windowsVolumeInformation(root: String): WindowsVolumeInfo {
        val volumeName = CharArray(1_024)
        val fileSystemName = CharArray(256)
        val serial = IntByReference()
        val maximumComponent = IntByReference()
        val flags = IntByReference()
        check(windowsKernel32.GetVolumeInformationW(WString(root), volumeName, volumeName.size, serial,
            maximumComponent, flags, fileSystemName, fileSystemName.size) != 0) {
            "Windows report custody could not observe volume information (${Native.getLastError()})"
        }
        return WindowsVolumeInfo(
            fileSystem = nulString(fileSystemName),
            serial = serial.value.toLong() and 0xffffffffL,
            readOnly = flags.value and FILE_READ_ONLY_VOLUME != 0,
        )
    }

    private fun windowsVolumeInformationByHandle(handle: Pointer): WindowsVolumeInfo {
        val volumeName = CharArray(1_024)
        val fileSystemName = CharArray(256)
        val serial = IntByReference()
        val maximumComponent = IntByReference()
        val flags = IntByReference()
        check(windowsKernel32.GetVolumeInformationByHandleW(handle, volumeName, volumeName.size, serial,
            maximumComponent, flags, fileSystemName, fileSystemName.size) != 0) {
            "Windows report custody could not observe handle volume information (${Native.getLastError()})"
        }
        return WindowsVolumeInfo(
            fileSystem = nulString(fileSystemName),
            serial = serial.value.toLong() and 0xffffffffL,
            readOnly = flags.value and FILE_READ_ONLY_VOLUME != 0,
        )
    }

    private fun windowsFinalPath(handle: Pointer): String {
        val buffer = CharArray(32_768)
        val length = windowsKernel32.GetFinalPathNameByHandleW(handle, buffer, buffer.size, 0)
        check(length in 1 until buffer.size) {
            "Windows report custody could not observe the final path (${Native.getLastError()})"
        }
        return buffer.concatToString(0, length)
    }

    private fun rejectMappedDrive(mountRoot: String) {
        val buffer = CharArray(32_768)
        val length = IntByReference(buffer.size)
        val result = windowsMpr.WNetGetConnectionW(WString(mountRoot.take(2)), buffer, length)
        // Success or ERROR_MORE_DATA proves a network connection behind the drive letter.
        check(result != 0 && result != ERROR_MORE_DATA) {
            "Windows report custody rejects mapped/network drives"
        }
    }

    private fun windowsFileInformation(handle: Pointer): WindowsByHandleFileInformation {
        val info = WindowsByHandleFileInformation()
        check(windowsKernel32.GetFileInformationByHandle(handle, info) != 0) {
            "Windows report custody could not observe the kernel file identity (${Native.getLastError()})"
        }
        info.read()
        return info
    }

    private inline fun <T> withWindowsHandle(path: Path, directory: Boolean, access: Int,
        block: (Pointer) -> T): T {
        val flags = FILE_FLAG_OPEN_REPARSE_POINT or if (directory) FILE_FLAG_BACKUP_SEMANTICS else 0
        val handle = windowsKernel32.CreateFileW(WString(windowsNativePath(path)), access, FILE_SHARE_ALL,
            null, OPEN_EXISTING, flags, null)
        if (Pointer.nativeValue(handle) == INVALID_HANDLE_VALUE) {
            error("Windows report custody could not open the object (${Native.getLastError()})")
        }
        try { return block(handle) } finally {
            check(windowsKernel32.CloseHandle(handle) != 0) { "Windows report custody handle close failed" }
        }
    }

    private fun windowsNativePath(path: Path): String {
        val text = path.toAbsolutePath().normalize().toString()
        check(!text.startsWith("\\\\") || text.startsWith("\\\\?\\")) {
            "Windows report custody rejects UNC/device paths"
        }
        if (text.startsWith("\\\\?\\")) return text
        check(Regex("^[A-Za-z]:\\\\").containsMatchIn(text)) {
            "Windows report custody requires a drive-letter path"
        }
        return "\\\\?\\$text"
    }

    private fun nulString(buffer: CharArray): String {
        val end = buffer.indexOf('\u0000')
        check(end >= 1) { "Windows report custody observed an invalid native string" }
        return buffer.concatToString(0, end)
    }

    private const val ACL_TYPE_EXTENDED = 0x00000100
    private const val ACL_FIRST_ENTRY = 0
    private const val ENOENT = 2
    private const val EINVAL = 22
    private const val FILE_READ_ATTRIBUTES = 0x00000080
    private const val READ_CONTROL = 0x00020000
    private const val WRITE_DAC = 0x00040000
    private const val WRITE_OWNER = 0x00080000
    private const val FILE_ALL_ACCESS = 0x001F01FF
    private const val TOKEN_QUERY = 0x0008
    private const val TOKEN_USER_CLASS = 1
    private const val ERROR_INSUFFICIENT_BUFFER = 122
    private const val SE_FILE_OBJECT = 1
    private const val OWNER_SECURITY_INFORMATION = 0x00000001
    private const val DACL_SECURITY_INFORMATION = 0x00000004
    private const val PROTECTED_DACL_SECURITY_INFORMATION = -0x80000000
    private const val INHERIT_ONLY_ACE = 0x08
    private const val FILE_SHARE_ALL = 0x00000007
    private const val OPEN_EXISTING = 3
    private const val FILE_FLAG_OPEN_REPARSE_POINT = 0x00200000
    private const val FILE_FLAG_BACKUP_SEMANTICS = 0x02000000
    private const val FILE_ATTRIBUTE_DIRECTORY = 0x00000010
    private const val FILE_ATTRIBUTE_REPARSE_POINT = 0x00000400
    private const val FILE_READ_ONLY_VOLUME = 0x00080000
    private const val ERROR_MORE_DATA = 234
    private const val INVALID_HANDLE_VALUE = -1L
}

internal data class WindowsVolumeObservation(
    val driveType: Int,
    val fileSystem: String,
    val volumeSerialNumber: Long,
    val readOnly: Boolean,
    val mountRoot: String,
    val volumeGuid: String,
    val finalPath: String,
)

internal class WindowsVolumeInfo(val fileSystem: String, val serial: Long, val readOnly: Boolean)

@Structure.FieldOrder(
    "dwFileAttributes", "ftCreationTime", "ftLastAccessTime", "ftLastWriteTime",
    "dwVolumeSerialNumber", "nFileSizeHigh", "nFileSizeLow", "nNumberOfLinks",
    "nFileIndexHigh", "nFileIndexLow",
)
internal class WindowsByHandleFileInformation : Structure() {
    @JvmField var dwFileAttributes: Int = 0
    @JvmField var ftCreationTime: WindowsFileTime = WindowsFileTime()
    @JvmField var ftLastAccessTime: WindowsFileTime = WindowsFileTime()
    @JvmField var ftLastWriteTime: WindowsFileTime = WindowsFileTime()
    @JvmField var dwVolumeSerialNumber: Int = 0
    @JvmField var nFileSizeHigh: Int = 0
    @JvmField var nFileSizeLow: Int = 0
    @JvmField var nNumberOfLinks: Int = 0
    @JvmField var nFileIndexHigh: Int = 0
    @JvmField var nFileIndexLow: Int = 0
}

@Structure.FieldOrder("dwLowDateTime", "dwHighDateTime")
internal class WindowsFileTime : Structure() {
    @JvmField var dwLowDateTime: Int = 0
    @JvmField var dwHighDateTime: Int = 0
}

@Structure.FieldOrder("length", "descriptor", "inheritHandle")
internal class WindowsReportSecurityAttributes : Structure() {
    @JvmField var length: Int = 0
    @JvmField var descriptor: Pointer? = null
    @JvmField var inheritHandle: Int = 0
}

private interface MacLibC : Library {
    fun geteuid(): Int
    fun acl_get_file(path: String, type: Int): Pointer?
    fun acl_get_entry(acl: Pointer, entryId: Int, entry: PointerByReference): Int
    fun acl_free(obj: Pointer): Int
}

private interface WindowsKernel32 : StdCallLibrary {
    fun GetCurrentProcess(): Pointer
    fun LocalFree(memory: Pointer): Pointer?
    fun CreateDirectoryW(pathName: WString, securityAttributes: Pointer?): Int
    fun GetDriveTypeW(rootPathName: WString): Int
    fun GetVolumePathNameW(fileName: WString, volumePathName: CharArray, bufferLength: Int): Int
    fun GetVolumeNameForVolumeMountPointW(volumeMountPoint: WString, volumeName: CharArray,
        bufferLength: Int): Int
    fun GetVolumeInformationW(rootPathName: WString, volumeNameBuffer: CharArray?,
        volumeNameSize: Int, volumeSerialNumber: IntByReference?, maximumComponentLength: IntByReference?,
        fileSystemFlags: IntByReference?, fileSystemNameBuffer: CharArray?, fileSystemNameSize: Int): Int
    fun GetVolumeInformationByHandleW(hFile: Pointer, volumeNameBuffer: CharArray?,
        volumeNameSize: Int, volumeSerialNumber: IntByReference?, maximumComponentLength: IntByReference?,
        fileSystemFlags: IntByReference?, fileSystemNameBuffer: CharArray?, fileSystemNameSize: Int): Int
    fun GetFinalPathNameByHandleW(handle: Pointer, buffer: CharArray, length: Int, flags: Int): Int
    fun GetFileInformationByHandle(handle: Pointer, information: WindowsByHandleFileInformation): Int
    fun CreateFileW(fileName: WString, desiredAccess: Int, shareMode: Int, securityAttributes: Pointer?,
        creationDisposition: Int, flagsAndAttributes: Int, templateFile: Pointer?): Pointer
    fun CloseHandle(handle: Pointer): Int
}

private interface WindowsAdvapi32 : StdCallLibrary {
    fun OpenProcessToken(processHandle: Pointer, desiredAccess: Int, tokenHandle: PointerByReference): Int
    fun GetTokenInformation(tokenHandle: Pointer, tokenInformationClass: Int, tokenInformation: Pointer?,
        tokenInformationLength: Int, returnLength: IntByReference): Int
    fun IsValidSid(sid: Pointer): Int
    fun GetLengthSid(sid: Pointer): Int
    fun EqualSid(sid1: Pointer, sid2: Pointer): Int
    fun ConvertSidToStringSidW(sid: Pointer, stringSid: PointerByReference): Int
    fun ConvertStringSecurityDescriptorToSecurityDescriptorW(stringSecurityDescriptor: WString,
        stringSdRevision: Int, securityDescriptor: PointerByReference, securityDescriptorSize: IntByReference?): Int
    fun GetSecurityDescriptorDacl(securityDescriptor: Pointer, daclPresent: IntByReference,
        dacl: PointerByReference, daclDefaulted: IntByReference): Int
    fun GetSecurityDescriptorControl(securityDescriptor: Pointer, control: ShortByReference, revision: IntByReference): Int
    fun GetSecurityInfo(handle: Pointer, objectType: Int, securityInfo: Int, owner: PointerByReference?,
        group: PointerByReference?, dacl: PointerByReference?, sacl: PointerByReference?,
        securityDescriptor: PointerByReference): Int
    fun SetSecurityInfo(handle: Pointer, objectType: Int, securityInfo: Int, owner: Pointer?,
        group: Pointer?, dacl: Pointer?, sacl: Pointer?): Int
    fun IsValidAcl(acl: Pointer): Int
    fun GetAce(acl: Pointer, aceIndex: Int, ace: PointerByReference): Int
}

private interface WindowsMpr : StdCallLibrary {
    fun WNetGetConnectionW(localName: WString, remoteName: CharArray, length: IntByReference): Int
}
