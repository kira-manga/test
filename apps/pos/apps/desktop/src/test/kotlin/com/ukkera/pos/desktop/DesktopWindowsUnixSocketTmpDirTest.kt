package com.ukkera.pos.desktop

import com.sun.jna.Platform
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopWindowsUnixSocketTmpDirTest {
    @Test
    fun `does nothing on non-Windows platforms`() {
        var written: Pair<String, String>? = null
        val result = DesktopWindowsUnixSocketTmpDir.configure(
            isWindows = false,
            existingOverride = null,
            tempEnv = "C:\\Users\\cashier\\AppData\\Local\\Temp",
            currentTmpDir = "C:\\Users\\cashier\\AppData\\Local\\Temp",
            userHome = "C:\\Users\\cashier",
            setProperty = { k, v -> written = k to v },
            prepareDirectory = { true },
        )
        assertNull(result)
        assertNull(written)
    }

    @Test
    fun `preserves explicit jdk net unixdomain tmpdir override`() {
        var written: Pair<String, String>? = null
        val result = DesktopWindowsUnixSocketTmpDir.configure(
            isWindows = true,
            existingOverride = "C:\\CustomIpc",
            tempEnv = "C:\\Users\\cashier\\AppData\\Local\\Temp",
            currentTmpDir = "C:\\Users\\cashier\\AppData\\Local\\Temp",
            userHome = "C:\\Users\\cashier",
            setProperty = { k, v -> written = k to v },
            prepareDirectory = { true },
        )
        assertNull(result)
        assertNull(written)
    }

    @Test
    fun `skips override when both TEMP and java io tmpdir are short and non-MSIX`() {
        var written: Pair<String, String>? = null
        var prepareCalled = false
        val result = DesktopWindowsUnixSocketTmpDir.configure(
            isWindows = true,
            existingOverride = null,
            tempEnv = "C:\\ShortTmp",
            currentTmpDir = "C:\\ShortTmp",
            userHome = "C:\\Users\\cashier",
            setProperty = { k, v -> written = k to v },
            prepareDirectory = { prepareCalled = true; true },
        )
        assertNull(result)
        assertNull(written)
        assertFalse(prepareCalled)
    }

    @Test
    fun `triggers override when either TEMP env or java io tmpdir is blank, MSIX-virtualized, or overlong`() {
        assertTrue(DesktopWindowsUnixSocketTmpDir.needsOverride("C:\\Users\\runneradmin\\AppData\\Local\\Temp\\", "C:\\Short"))
        assertTrue(DesktopWindowsUnixSocketTmpDir.needsOverride("C:\\Short", "C:\\Users\\runneradmin\\AppData\\Local\\Temp\\"))
        assertTrue(DesktopWindowsUnixSocketTmpDir.needsOverride("", "C:\\Short"))
        assertTrue(DesktopWindowsUnixSocketTmpDir.needsOverride("   ", "C:\\Short"))
        assertTrue(
            DesktopWindowsUnixSocketTmpDir.needsOverride(
                "C:\\Users\\runneradmin\\AppData\\Local\\Packages\\Ukkera.POS.Test_n9kkbga0qmnm6\\LocalCache\\Local\\Temp",
                null,
            ),
        )
        assertTrue(DesktopWindowsUnixSocketTmpDir.needsOverride("C:\\Users\\cashier\\AppData\\Roaming\\Temp", null))
        assertTrue(DesktopWindowsUnixSocketTmpDir.needsOverride("C:\\Users\\cashier\\Packages", null))
        assertTrue(DesktopWindowsUnixSocketTmpDir.needsOverride("C:\\Users\\cashier\\LocalCache", null))
        assertTrue(DesktopWindowsUnixSocketTmpDir.needsOverride("C:\\" + "a".repeat(80), "C:\\Short"))
        assertTrue(DesktopWindowsUnixSocketTmpDir.needsOverride(null, null))
        assertFalse(DesktopWindowsUnixSocketTmpDir.needsOverride("C:\\ShortTmp", "C:\\ShortTmp"))
        assertFalse(DesktopWindowsUnixSocketTmpDir.needsOverride(null, "C:\\ShortTmp"))

        var written: Pair<String, String>? = null
        var preparedPath: String? = null
        val result = DesktopWindowsUnixSocketTmpDir.configure(
            isWindows = true,
            existingOverride = null,
            tempEnv = "C:\\Users\\runneradmin\\AppData\\Local\\Temp\\",
            currentTmpDir = "C:\\Short",
            userHome = "C:\\Users\\runneradmin",
            setProperty = { k, v -> written = k to v },
            prepareDirectory = { path -> preparedPath = path; true },
        )
        val expected = "C:\\Users\\runneradmin\\${DesktopWindowsUnixSocketTmpDir.SOCKET_DIR_NAME}"
        assertEquals(expected, result)
        assertEquals(expected, preparedPath)
        assertEquals(DesktopWindowsUnixSocketTmpDir.UNIX_DOMAIN_TMPDIR_PROPERTY to expected, written)
    }

    @Test
    fun `rejects unsafe Windows user home paths across all OSes and enumerates all ancestor directories`() {
        assertEquals(
            "C:\\Users\\cashier\\${DesktopWindowsUnixSocketTmpDir.SOCKET_DIR_NAME}",
            DesktopWindowsUnixSocketTmpDir.resolveSafeWindowsCandidate("C:\\Users\\cashier\\"),
        )
        assertEquals(
            listOf("C:\\Users", "C:\\Users\\custom", "C:\\Users\\custom\\cashier"),
            DesktopWindowsUnixSocketTmpDir.ancestorDirectories("C:\\Users\\custom\\cashier\\.ukkera-pos-ipc"),
        )
        assertEquals(emptyList(), DesktopWindowsUnixSocketTmpDir.ancestorDirectories("C:\\.ukkera-pos-ipc"))

        // Overlong ASCII and multi-byte Arabic homes (> 72 UTF-8 bytes) fall back to short ASCII ProgramData path (#857).
        val overlongAsciiHome = "C:\\Users\\" + "x".repeat(60)
        val asciiFallback = DesktopWindowsUnixSocketTmpDir.resolveSafeWindowsCandidate(overlongAsciiHome, "C:\\ProgramData")
        assertEquals(
            "C:\\ProgramData\\UkkeraPOS\\ipc\\${DesktopWindowsUnixSocketTmpDir.sha256UserPrefix12(overlongAsciiHome)}",
            asciiFallback,
        )
        assertTrue(DesktopWindowsUnixSocketTmpDir.isProgramDataFallbackPath(asciiFallback!!))
        assertTrue(asciiFallback.toByteArray(Charsets.UTF_8).size <= DesktopWindowsUnixSocketTmpDir.MAX_SAFE_TMPDIR_UTF8_BYTES)

        val multiByteArabicHome = "C:\\Users\\" + "أ".repeat(30) // 39 chars, 69 UTF-8 bytes -> + 16 = 85 UTF-8 bytes > 72
        val arabicFallback = DesktopWindowsUnixSocketTmpDir.resolveSafeWindowsCandidate(multiByteArabicHome, "C:\\ProgramData")
        assertEquals(
            "C:\\ProgramData\\UkkeraPOS\\ipc\\${DesktopWindowsUnixSocketTmpDir.sha256UserPrefix12(multiByteArabicHome)}",
            arabicFallback,
        )
        assertTrue(DesktopWindowsUnixSocketTmpDir.isProgramDataFallbackPath(arabicFallback!!))
        assertTrue(arabicFallback.toByteArray(Charsets.UTF_8).size <= DesktopWindowsUnixSocketTmpDir.MAX_SAFE_TMPDIR_UTF8_BYTES)
        assertEquals(
            listOf("C:\\ProgramData", "C:\\ProgramData\\UkkeraPOS", "C:\\ProgramData\\UkkeraPOS\\ipc"),
            DesktopWindowsUnixSocketTmpDir.ancestorDirectories(arabicFallback),
        )
        assertTrue(asciiFallback != arabicFallback)
        // Relative path
        assertNull(DesktopWindowsUnixSocketTmpDir.resolveSafeWindowsCandidate("Users\\cashier"))
        // Traversal segments
        assertNull(DesktopWindowsUnixSocketTmpDir.resolveSafeWindowsCandidate("C:\\Users\\a\\..\\b"))
        assertNull(DesktopWindowsUnixSocketTmpDir.resolveSafeWindowsCandidate("C:\\Users\\.\\a"))
        // UNC network share & Win32 device paths
        assertNull(DesktopWindowsUnixSocketTmpDir.resolveSafeWindowsCandidate("\\\\fileserver\\share\\cashier"))
        assertNull(DesktopWindowsUnixSocketTmpDir.resolveSafeWindowsCandidate("//fileserver/share/cashier"))
        assertNull(DesktopWindowsUnixSocketTmpDir.resolveSafeWindowsCandidate("\\\\?\\C:\\Users\\cashier"))
        assertNull(DesktopWindowsUnixSocketTmpDir.resolveSafeWindowsCandidate("\\\\.\\C:\\Users\\cashier"))
        // Bare drive root or MSIX virtualized home
        assertNull(DesktopWindowsUnixSocketTmpDir.resolveSafeWindowsCandidate("C:\\"))
        assertNull(DesktopWindowsUnixSocketTmpDir.resolveSafeWindowsCandidate("C:\\Users\\a\\AppData\\Local\\Packages\\p"))
        assertNull(DesktopWindowsUnixSocketTmpDir.resolveSafeWindowsCandidate("C:\\Users\\a\\LocalCache"))
        assertNull(DesktopWindowsUnixSocketTmpDir.resolveSafeWindowsCandidate("C:\\Users\\a\\Packages"))
        assertNull(DesktopWindowsUnixSocketTmpDir.resolveSafeWindowsCandidate("C:\\Users\\a\u0000b"))
    }

    @Test
    fun `fails safely when directory preparation returns false or throws`() {
        var written: Pair<String, String>? = null
        val falseResult = DesktopWindowsUnixSocketTmpDir.configure(
            isWindows = true,
            existingOverride = null,
            tempEnv = "C:\\Users\\cashier\\AppData\\Local\\Temp",
            currentTmpDir = null,
            userHome = "C:\\Users\\cashier",
            setProperty = { k, v -> written = k to v },
            prepareDirectory = { false },
        )
        assertNull(falseResult)
        assertNull(written)

        val throwResult = DesktopWindowsUnixSocketTmpDir.configure(
            isWindows = true,
            existingOverride = null,
            tempEnv = "C:\\Users\\cashier\\AppData\\Local\\Temp",
            currentTmpDir = null,
            userHome = "C:\\Users\\cashier",
            setProperty = { k, v -> written = k to v },
            prepareDirectory = { error("ACL failure") },
        )
        assertNull(throwResult)
        assertNull(written)
    }

    @Test
    fun `builds strict SE_DACL_PROTECTED OICI owner-only SDDL and handles both numeric SIDs and well-known SDDL aliases`() {
        val userSid = "S-1-5-21-3623811015-3361044348-30300820-1013"
        assertEquals(
            "O:${userSid}D:P(A;OICI;FA;;;${userSid})",
            DesktopWindowsUnixSocketTmpDir.buildOwnerOnlyDirectorySddl(userSid),
        )
        assertFailsWith<IllegalArgumentException> {
            DesktopWindowsUnixSocketTmpDir.buildOwnerOnlyDirectorySddl("S-1-5-21-1)(A;;FA;;;WD")
        }
        assertTrue(DesktopWindowsUnixSocketTmpDir.isAllowedExistingWindowsOwnerSid(userSid, userSid))
        assertTrue(DesktopWindowsUnixSocketTmpDir.isAllowedExistingWindowsOwnerSid("S-1-5-32-544", userSid))
        assertFalse(DesktopWindowsUnixSocketTmpDir.isAllowedExistingWindowsOwnerSid("S-1-5-21-999-999-999-1001", userSid))
        assertFalse(DesktopWindowsUnixSocketTmpDir.isAllowedExistingWindowsOwnerSid("S-1-1-0", userSid))

        // Canonical ACE extraction works for both arbitrary numeric SIDs and Windows built-in aliases (e.g. RID 500 -> LA)
        val numericAce = DesktopWindowsUnixSocketTmpDir.extractCanonicalAceSection("D:P(A;OICI;FA;;;${userSid})")
        assertEquals("(A;OICI;FA;;;${userSid})", numericAce)
        val localAdminAce = DesktopWindowsUnixSocketTmpDir.extractCanonicalAceSection("D:P(A;OICI;FA;;;LA)")
        assertEquals("(A;OICI;FA;;;LA)", localAdminAce)
        assertNull(DesktopWindowsUnixSocketTmpDir.extractCanonicalAceSection("D:P(A;OICI;FA;;;LA)(A;OICI;FA;;;WD)"))

        assertTrue(DesktopWindowsUnixSocketTmpDir.isValidProtectedOwnerOnlyDaclSddl("D:P(A;OICI;FA;;;${userSid})", numericAce!!))
        assertTrue(DesktopWindowsUnixSocketTmpDir.isValidProtectedOwnerOnlyDaclSddl("D:PAI(A;OICI;FA;;;${userSid})", numericAce))
        assertTrue(DesktopWindowsUnixSocketTmpDir.isValidProtectedOwnerOnlyDaclSddl("D:PAI(A;OICI;FA;;;LA)", localAdminAce!!))
        assertFalse(DesktopWindowsUnixSocketTmpDir.isValidProtectedOwnerOnlyDaclSddl("D:AAIRP(A;OICI;FA;;;LA)", localAdminAce))
        assertFalse(DesktopWindowsUnixSocketTmpDir.isValidProtectedOwnerOnlyDaclSddl("D:(A;OICI;FA;;;${userSid})", numericAce))
        assertFalse(
            DesktopWindowsUnixSocketTmpDir.isValidProtectedOwnerOnlyDaclSddl(
                "D:P(A;OICI;FA;;;${userSid})(A;OICI;FA;;;WD)",
                numericAce,
            ),
        )
        assertFalse(DesktopWindowsUnixSocketTmpDir.isValidProtectedOwnerOnlyDaclSddl("D:P(A;;FA;;;${userSid})", numericAce))
        assertFalse(DesktopWindowsUnixSocketTmpDir.isValidProtectedOwnerOnlyDaclSddl("D:P(A;OICI;FA;;;S-1-5-32-544)", numericAce))
    }

    @Test
    fun `Windows runtime creates protected owner-only directory, stays idempotent, and rejects regular files`() {
        if (!Platform.isWindows()) return
        val base = createTempDirectory("ukkera-win-ipc")
        try {
            val target = base.resolve(DesktopWindowsUnixSocketTmpDir.SOCKET_DIR_NAME)
            assertTrue(DesktopWindowsUnixSocketTmpDir.ensureWindowsOwnerOnlyDirectory(target.toString()))
            assertTrue(Files.isDirectory(target))
            // Idempotent re-validation on existing directory
            assertTrue(DesktopWindowsUnixSocketTmpDir.ensureWindowsOwnerOnlyDirectory(target.toString()))
            // Rejects regular file at target path
            val regularFile = base.resolve("not-a-dir")
            Files.writeString(regularFile, "file")
            assertFalse(DesktopWindowsUnixSocketTmpDir.ensureWindowsOwnerOnlyDirectory(regularFile.toString()))
        } finally {
            base.toFile().deleteRecursively()
        }
    }

    @Test
    fun `Main invokes Windows Unix socket tmpdir configuration at top of main before service branch`() {
        val mainPath = listOf(
            Path.of("src/main/kotlin/com/ukkera/pos/desktop/Main.kt"),
            Path.of("apps/desktop/src/main/kotlin/com/ukkera/pos/desktop/Main.kt"),
            Path.of("apps/pos/apps/desktop/src/main/kotlin/com/ukkera/pos/desktop/Main.kt"),
        ).first { Files.isRegularFile(it) }
        val mainSource = mainPath.toFile().readText()
        val mainFnIdx = mainSource.indexOf("fun main(")
        val identityProbeIdx = mainSource.indexOf("DesktopIdentityProbe.ARGUMENT")
        val serviceIdx = mainSource.indexOf("DesktopWindowsService.ARGUMENT")
        val configureIdx = mainSource.indexOf("DesktopWindowsUnixSocketTmpDir.configure()")
        val observeIdx = mainSource.indexOf("DesktopClientComposition.observe()")
        assertTrue(mainFnIdx > 0 && configureIdx > mainFnIdx, "Expected configure() inside main()")
        assertTrue(identityProbeIdx > configureIdx, "Expected configure() at top of main() before probes")
        assertTrue(serviceIdx > configureIdx, "Expected configure() BEFORE --service branching (#857)")
        assertTrue(observeIdx > configureIdx, "Expected configure() before DesktopClientComposition.observe()")
    }
}
