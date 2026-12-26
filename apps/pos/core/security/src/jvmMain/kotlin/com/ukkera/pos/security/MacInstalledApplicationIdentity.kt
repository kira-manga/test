package com.ukkera.pos.security

import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLong
import com.sun.jna.Platform
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

/**
 * Captures the signed packaged macOS UI process, then compares its actual signing tuple with
 * the original expected target. Generic JVM launches are refused. Native observations are DATA;
 * this API never creates keys, approves P1, or grants a service/history/employee authority.
 * Service supervision and custody use a separate native owner and are not inferred from UI facts.
 */
public object MacInstalledApplicationIdentity {
    private val verifiedUiContinuities =
        java.util.concurrent.ConcurrentHashMap<Pair<Int, SelfOwnedMacUiIdentityV2>, MacVerifiedUiContinuity>()

    public fun captureUi(expected: SelfOwnedMacUiIdentityV2):
        SelfOwnedInstalledIdentityResultV2<SelfOwnedMacUiIdentityV2> =
        capture(expected.signingIdentifier, expected.teamIdentifier, expected)

    /**
     * Kernel-enforced continuity check for the signed macOS UI process. The first call for a given
     * `(pid, expected)` performs full bundle + Apple-anchor verification ([captureUi]) and binds
     * a live XNU `csops` (`CS_OPS_STATUS`/`CS_VALID`, `CS_OPS_CDHASH`, launcher `Files.isSameFile`)
     * continuity token; subsequent hot-path calls re-verify kernel `csops` directly without
     * re-hashing the ~200 MB `.app` bundle or invoking `trustd` XPC on every key/journal operation.
     */
    public fun verifyUiContinuity(expected: SelfOwnedMacUiIdentityV2):
        SelfOwnedInstalledIdentityResultV2<SelfOwnedMacUiIdentityV2> {
        if (!Platform.isMac() || Native.POINTER_SIZE != 8) {
            return refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_PLATFORM_MISMATCH)
        }
        val actualPid = ProcessHandle.current().pid().toInt()
        val cacheKey = actualPid to expected
        verifiedUiContinuities[cacheKey]?.let { token ->
            return verifyUiContinuityToken(token)
        }
        val verified = when (val full = captureUi(expected)) {
            is SelfOwnedInstalledIdentityResultV2.Refused -> return SelfOwnedInstalledIdentityResultV2.Refused(full.code)
            is SelfOwnedInstalledIdentityResultV2.Data -> full.value
        }
        return try {
            val (statusRc, statusFlags) = readDynamicCsStatus(actualPid)
            val (cdHashRc, cdHash) = readDynamicCdHash(actualPid)
            try {
                if (!isDynamicCodeSigningValid(statusRc, statusFlags) || !isValidCdHash(cdHashRc, cdHash)) {
                    return refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_SIGNER_TRUST)
                }
                val launcher = References().use { requirePackagedLauncher(it) }
                verifiedUiContinuities[cacheKey] = MacVerifiedUiContinuity(verified, actualPid, cdHash, launcher)
                SelfOwnedInstalledIdentityResultV2.Data(verified)
            } finally {
                cdHash.fill(0)
            }
        } catch (_: UnsupportedLauncher) {
            refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_PROCESS_IDENTITY_UNSUPPORTED)
        } catch (_: Exception) {
            refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_NATIVE_OBSERVATION_UNAVAILABLE)
        } catch (_: LinkageError) {
            refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_NATIVE_OBSERVATION_UNAVAILABLE)
        }
    }

    private fun verifyUiContinuityToken(expected: MacVerifiedUiContinuity):
        SelfOwnedInstalledIdentityResultV2<SelfOwnedMacUiIdentityV2> {
        return try {
            val actualPid = ProcessHandle.current().pid().toInt()
            val (statusRc, statusFlags) = readDynamicCsStatus(actualPid)
            val (cdHashRc, actualCdHash) = readDynamicCdHash(actualPid)
            val expectedCdHash = expected.copyCdHash()
            try {
                val actualLauncher = References().use { requirePackagedLauncher(it) }
                val sameLauncher = Files.isSameFile(actualLauncher, expected.launcherPath)
                if (!matchesVerifiedContinuity(
                        expectedPid = expected.pid,
                        actualPid = actualPid,
                        csopsStatusRc = statusRc,
                        csStatusFlags = statusFlags,
                        csopsCdHashRc = cdHashRc,
                        expectedCdHash = expectedCdHash,
                        actualCdHash = actualCdHash,
                        sameLauncherFile = sameLauncher,
                    )
                ) {
                    verifiedUiContinuities.remove(expected.pid to expected.identity, expected)
                    return refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_SIGNER_TRUST)
                }
                SelfOwnedInstalledIdentityResultV2.Data(expected.identity)
            } finally {
                actualCdHash.fill(0)
                expectedCdHash.fill(0)
            }
        } catch (_: UnsupportedLauncher) {
            refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_PROCESS_IDENTITY_UNSUPPORTED)
        } catch (_: Exception) {
            refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_NATIVE_OBSERVATION_UNAVAILABLE)
        } catch (_: LinkageError) {
            refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_NATIVE_OBSERVATION_UNAVAILABLE)
        }
    }

    /**
     * The same packaged-launcher, Apple-anchor, Team-ID and designated-requirement checks for the
     * Master service mode of the SAME signed app (launchd-supervised; macOS is test-only).
     */
    public fun captureService(expected: SelfOwnedMacServiceIdentityV2):
        SelfOwnedInstalledIdentityResultV2<SelfOwnedMacServiceIdentityV2> =
        captureServiceWithResourcePolicy(expected, validateResources = true)

    /**
     * Captures full bundle + Apple-anchor code-signing verification ([captureService]) and binds a
     * live XNU kernel continuity token (`pid`, `CS_OPS_STATUS`/`CS_VALID`, `CS_OPS_CDHASH`, and
     * canonical packaged launcher path) so subsequent in-process continuity checks stay kernel-enforced
     * without invoking `trustd` XPC on every `requireCurrent()` inside a 30-second watched operation.
     */
    internal fun captureServiceWithContinuity(expected: SelfOwnedMacServiceIdentityV2):
        SelfOwnedInstalledIdentityResultV2<MacVerifiedServiceContinuity> {
        val verified = when (val full = captureService(expected)) {
            is SelfOwnedInstalledIdentityResultV2.Refused -> return SelfOwnedInstalledIdentityResultV2.Refused(full.code)
            is SelfOwnedInstalledIdentityResultV2.Data -> full.value
        }
        return try {
            val pid = ProcessHandle.current().pid().toInt()
            val (statusRc, statusFlags) = readDynamicCsStatus(pid)
            val (cdHashRc, cdHash) = readDynamicCdHash(pid)
            try {
                if (!isDynamicCodeSigningValid(statusRc, statusFlags) || !isValidCdHash(cdHashRc, cdHash)) {
                    return refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_SIGNER_TRUST)
                }
                val launcher = References().use { requirePackagedLauncher(it) }
                SelfOwnedInstalledIdentityResultV2.Data(MacVerifiedServiceContinuity(verified, pid, cdHash, launcher))
            } finally {
                cdHash.fill(0)
            }
        } catch (_: UnsupportedLauncher) {
            refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_PROCESS_IDENTITY_UNSUPPORTED)
        } catch (_: Exception) {
            refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_NATIVE_OBSERVATION_UNAVAILABLE)
        } catch (_: LinkageError) {
            refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_NATIVE_OBSERVATION_UNAVAILABLE)
        }
    }

    /**
     * Kernel-enforced continuity check for an already full-bundle-verified Master service process.
     * Verifies live `pid`, kernel dynamic `CS_VALID` (`csops(CS_OPS_STATUS)`), constant-time kernel
     * Code Directory hash equality (`csops(CS_OPS_CDHASH)`), and canonical packaged `.app` launcher
     * continuity (`proc_pidpath` + `CFBundleGetMainBundle` + `Files.isSameFile`).
     */
    internal fun verifyServiceContinuity(expected: MacVerifiedServiceContinuity):
        SelfOwnedInstalledIdentityResultV2<SelfOwnedMacServiceIdentityV2> {
        if (!Platform.isMac() || Native.POINTER_SIZE != 8) {
            return refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_PLATFORM_MISMATCH)
        }
        return try {
            val actualPid = ProcessHandle.current().pid().toInt()
            val (statusRc, statusFlags) = readDynamicCsStatus(actualPid)
            val (cdHashRc, actualCdHash) = readDynamicCdHash(actualPid)
            val expectedCdHash = expected.copyCdHash()
            try {
                val actualLauncher = References().use { requirePackagedLauncher(it) }
                val sameLauncher = Files.isSameFile(actualLauncher, expected.launcherPath)
                if (!matchesVerifiedContinuity(
                        expectedPid = expected.pid,
                        actualPid = actualPid,
                        csopsStatusRc = statusRc,
                        csStatusFlags = statusFlags,
                        csopsCdHashRc = cdHashRc,
                        expectedCdHash = expectedCdHash,
                        actualCdHash = actualCdHash,
                        sameLauncherFile = sameLauncher,
                    )
                ) {
                    return refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_SIGNER_TRUST)
                }
                SelfOwnedInstalledIdentityResultV2.Data(expected.identity)
            } finally {
                actualCdHash.fill(0)
                expectedCdHash.fill(0)
            }
        } catch (_: UnsupportedLauncher) {
            refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_PROCESS_IDENTITY_UNSUPPORTED)
        } catch (_: Exception) {
            refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_NATIVE_OBSERVATION_UNAVAILABLE)
        } catch (_: LinkageError) {
            refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_NATIVE_OBSERVATION_UNAVAILABLE)
        }
    }

    /**
     * Fast continuity recheck for an already full-bundle-verified Master service process without
     * re-hashing the ~200 MB JRE/JAR bundle resources.
     */
    internal fun captureServiceContinuity(expected: SelfOwnedMacServiceIdentityV2):
        SelfOwnedInstalledIdentityResultV2<SelfOwnedMacServiceIdentityV2> =
        captureServiceWithResourcePolicy(expected, validateResources = false)

    private fun captureServiceWithResourcePolicy(
        expected: SelfOwnedMacServiceIdentityV2,
        validateResources: Boolean,
    ): SelfOwnedInstalledIdentityResultV2<SelfOwnedMacServiceIdentityV2> =
        when (val actual = capture(expected.signingIdentifier, expected.teamIdentifier, null, validateResources)) {
            is SelfOwnedInstalledIdentityResultV2.Refused -> SelfOwnedInstalledIdentityResultV2.Refused(actual.code)
            is SelfOwnedInstalledIdentityResultV2.Data -> {
                val service = SelfOwnedMacServiceIdentityV2(actual.value.signingIdentifier, actual.value.teamIdentifier,
                    actual.value.designatedRequirementSha256)
                if (SelfOwnedInstalledIdentityV2.matches(expected, service)) SelfOwnedInstalledIdentityResultV2.Data(service)
                else SelfOwnedInstalledIdentityResultV2.Refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_IDENTITY_MISMATCH)
            }
        }

    /**
     * First-install observation: the same packaged-launcher, Apple-anchor and Team-ID trust checks
     * as [captureUi], returning the ACTUAL identity (including its designated-requirement digest)
     * so the original preparation can bind it. DATA only; never a later-session substitute.
     */
    public fun observeUi(signingIdentifier: String, teamIdentifier: String):
        SelfOwnedInstalledIdentityResultV2<SelfOwnedMacUiIdentityV2> = capture(signingIdentifier, teamIdentifier, null)

    /**
     * The running packaged app's own Team ID as recorded in its code signature, for the first-install
     * [observeUi] call. DATA only: [observeUi] still performs the Apple-anchor + Team-ID trust check.
     */
    public fun ownTeamIdentifier(): String? {
        if (!Platform.isMac() || Native.POINTER_SIZE != 8) return null
        return try {
            References().use { refs ->
                val code = refs.copy { MacSecurityNative.security.SecCodeCopySelf(0, it) }
                requirePackagedLauncher(refs)
                val static = refs.copy { MacSecurityNative.security.SecCodeCopyStaticCode(code, 0, it) }
                val info = refs.copy { MacSecurityNative.security.SecCodeCopySigningInformation(static, 2, it) }
                val team = MacSecurityNative.cf.CFDictionaryGetValue(info, MacSecurityNative.constant("kSecCodeInfoTeamIdentifier"))
                    ?: return null
                string(team).takeIf { SelfOwnedInstalledIdentityGrammarV2.teamIdentifier(it) }
            }
        } catch (_: Exception) { null }
    }

    internal const val DEVELOPER_ID_APPLICATION_PREFIX: String = "Developer ID Application: "

    /**
     * Builds the Apple-anchored designated requirement expression binding both the bundle's
     * [signingIdentifier] and the Developer ID leaf certificate's organizational unit
     * ([teamIdentifier]). Fails closed on malformed or quote/backslash-injected inputs.
     */
    internal fun buildDeveloperIdRequirement(signingIdentifier: String, teamIdentifier: String): String {
        require(SelfOwnedInstalledIdentityGrammarV2.signingIdentifier(signingIdentifier)) {
            "Invalid macOS signing identifier"
        }
        require(SelfOwnedInstalledIdentityGrammarV2.teamIdentifier(teamIdentifier)) {
            "Invalid macOS Team ID"
        }
        return "identifier \"$signingIdentifier\" and anchor apple generic and " +
            "certificate leaf[subject.OU] = \"$teamIdentifier\""
    }

    /**
     * Compares an expected Apple-anchor signing requirement against the string returned by
     * `SecRequirementCopyString`, normalizing grouping parentheses and quote delimiters while
     * rejecting unexpected tokens or malformed syntax.
     */
    internal fun matchesCompiledRequirement(expectedRequirement: String, compiledRequirement: String): Boolean =
        try {
            tokens(compiledRequirement) == tokens(expectedRequirement)
        } catch (_: IllegalStateException) {
            false
        }

    /**
     * Extracts and validates the 10-character Apple Team ID from a Developer ID Application P12
     * certificate common name (e.g. `Developer ID Application: Organization Name (ABCDE12345)`).
     * Returns `null` for non-Developer-ID, ad-hoc, malformed, or control-character inputs.
     */
    internal fun parseDeveloperIdTeamIdentifier(certificateCommonName: String): String? {
        if (!certificateCommonName.startsWith(DEVELOPER_ID_APPLICATION_PREFIX)) return null
        if (certificateCommonName.any { it.isISOControl() }) return null
        val openParen = certificateCommonName.lastIndexOf('(')
        if (openParen <= DEVELOPER_ID_APPLICATION_PREFIX.length || !certificateCommonName.endsWith(")")) return null
        val orgName = certificateCommonName.substring(DEVELOPER_ID_APPLICATION_PREFIX.length, openParen).trim()
        if (orgName.isEmpty()) return null
        val teamId = certificateCommonName.substring(openParen + 1, certificateCommonName.length - 1)
        return teamId.takeIf { SelfOwnedInstalledIdentityGrammarV2.teamIdentifier(it) }
    }

    internal const val K_SEC_CS_DO_NOT_VALIDATE_RESOURCES: Int = 1 shl 2
    internal const val CS_OPS_STATUS: Int = 0
    internal const val CS_OPS_CDHASH: Int = 5
    internal const val CS_CDHASH_LEN: Int = 20
    internal const val CS_VALID: Int = 0x00000001

    internal fun isDynamicCodeSigningValid(csopsReturn: Int, statusFlags: Int): Boolean =
        csopsReturn == 0 && (statusFlags and CS_VALID) != 0

    internal fun isValidCdHash(csopsReturn: Int, cdHash: ByteArray): Boolean =
        csopsReturn == 0 && cdHash.size == CS_CDHASH_LEN && cdHash.any { it != 0.toByte() }

    internal fun matchesVerifiedContinuity(
        expectedPid: Int,
        actualPid: Int,
        csopsStatusRc: Int,
        csStatusFlags: Int,
        csopsCdHashRc: Int,
        expectedCdHash: ByteArray,
        actualCdHash: ByteArray,
        sameLauncherFile: Boolean,
    ): Boolean =
        expectedPid > 0 &&
            actualPid == expectedPid &&
            isDynamicCodeSigningValid(csopsStatusRc, csStatusFlags) &&
            isValidCdHash(0, expectedCdHash) &&
            isValidCdHash(csopsCdHashRc, actualCdHash) &&
            MessageDigest.isEqual(expectedCdHash, actualCdHash) &&
            sameLauncherFile

    private val proc: MacProcessPath by lazy { Native.load("proc", MacProcessPath::class.java) }
    private val csopsLib: MacCsopsNative by lazy { Native.load("System", MacCsopsNative::class.java) }

    private fun capture(
        expectedSigningIdentifier: String,
        expectedTeam: String,
        expected: SelfOwnedMacUiIdentityV2?,
        validateResources: Boolean = true,
    ):
        SelfOwnedInstalledIdentityResultV2<SelfOwnedMacUiIdentityV2> {
        if (!Platform.isMac() || Native.POINTER_SIZE != 8) return refused(
            SelfOwnedInstalledIdentityRefusalV2.REFUSE_PLATFORM_MISMATCH)
        return try {
            References().use { refs ->
                val code = refs.copy { MacSecurityNative.security.SecCodeCopySelf(0, it) }
                requirePackagedLauncher(refs)
                val static = refs.copy { MacSecurityNative.security.SecCodeCopyStaticCode(code, 0, it) }
                val info = refs.copy {
                    MacSecurityNative.security.SecCodeCopySigningInformation(static, 2, it)
                }
                val signingId = string(checkNotNull(MacSecurityNative.cf.CFDictionaryGetValue(info,
                    MacSecurityNative.constant("kSecCodeInfoIdentifier"))))
                val team = string(checkNotNull(MacSecurityNative.cf.CFDictionaryGetValue(info,
                    MacSecurityNative.constant("kSecCodeInfoTeamIdentifier"))))
                if (!SelfOwnedInstalledIdentityGrammarV2.signingIdentifier(signingId) ||
                    !SelfOwnedInstalledIdentityGrammarV2.teamIdentifier(team)) return refused(
                    SelfOwnedInstalledIdentityRefusalV2.REFUSE_GRAMMAR)
                if (signingId != expectedSigningIdentifier || team != expectedTeam) return refused(
                    SelfOwnedInstalledIdentityRefusalV2.REFUSE_IDENTITY_MISMATCH)
                // Grammar excludes quote/backslash injection. Still read the compiled requirement
                // back and verify its complete tokens before relying on it as an Apple-anchor check.
                val requirementText = buildDeveloperIdRequirement(signingId, team)
                val text = refs.string(requirementText)
                val requirement = refs.copy {
                    MacSecurityNative.security.SecRequirementCreateWithString(text, 0, it)
                }
                val compiled = refs.copy {
                    MacSecurityNative.security.SecRequirementCopyString(requirement, 0, it)
                }
                check(matchesCompiledRequirement(requirementText, string(compiled))) {
                    "Compiled signing requirement differs"
                }
                if (validateResources) {
                    if (MacSecurityNative.security.SecCodeCheckValidity(code, 0, requirement) != 0) return refused(
                        SelfOwnedInstalledIdentityRefusalV2.REFUSE_SIGNER_TRUST)
                } else {
                    if (!checkDynamicCsValid()) return refused(
                        SelfOwnedInstalledIdentityRefusalV2.REFUSE_SIGNER_TRUST)
                    if (MacSecurityNative.security.SecStaticCodeCheckValidity(
                            static, K_SEC_CS_DO_NOT_VALIDATE_RESOURCES, requirement) != 0) return refused(
                        SelfOwnedInstalledIdentityRefusalV2.REFUSE_SIGNER_TRUST)
                }
                val designated = refs.copy {
                    MacSecurityNative.security.SecCodeCopyDesignatedRequirement(static, 0, it)
                }
                val designatedBytes = refs.copy {
                    MacSecurityNative.security.SecRequirementCopyData(designated, 0, it)
                }
                check(MacSecurityNative.cf.CFGetTypeID(designatedBytes) == MacSecurityNative.cf.CFDataGetTypeID())
                val length = MacSecurityNative.cf.CFDataGetLength(designatedBytes).toLong()
                check(length in 1..1_048_576) { "Designated requirement exceeds native observation capacity" }
                val blob = checkNotNull(MacSecurityNative.cf.CFDataGetBytePtr(designatedBytes))
                    .getByteArray(0, length.toInt())
                val digest = try { MessageDigest.getInstance("SHA-256").digest(blob)
                    .joinToString("") { "%02x".format(it.toInt() and 0xff) } } finally { blob.fill(0) }
                val actual = SelfOwnedMacUiIdentityV2(signingId, team, digest)
                if (expected != null && !SelfOwnedInstalledIdentityV2.matches(expected, actual)) return refused(
                    SelfOwnedInstalledIdentityRefusalV2.REFUSE_IDENTITY_MISMATCH)
                SelfOwnedInstalledIdentityResultV2.Data(actual)
            }
        } catch (_: UnsupportedLauncher) {
            refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_PROCESS_IDENTITY_UNSUPPORTED)
        } catch (_: Exception) {
            refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_NATIVE_OBSERVATION_UNAVAILABLE)
        } catch (_: LinkageError) {
            refused(SelfOwnedInstalledIdentityRefusalV2.REFUSE_NATIVE_OBSERVATION_UNAVAILABLE)
        }
    }

    private fun checkDynamicCsValid(): Boolean {
        val (rc, flags) = readDynamicCsStatus(ProcessHandle.current().pid().toInt())
        return isDynamicCodeSigningValid(rc, flags)
    }

    private fun readDynamicCsStatus(pid: Int): Pair<Int, Int> = Memory(4L).use { status ->
        status.clear()
        val rc = csopsLib.csops(pid, CS_OPS_STATUS, status, NativeLong(4L))
        rc to status.getInt(0)
    }

    private fun readDynamicCdHash(pid: Int): Pair<Int, ByteArray> = Memory(CS_CDHASH_LEN.toLong()).use { buf ->
        buf.clear()
        val rc = csopsLib.csops(pid, CS_OPS_CDHASH, buf, NativeLong(CS_CDHASH_LEN.toLong()))
        val bytes = if (rc == 0) buf.getByteArray(0, CS_CDHASH_LEN) else ByteArray(0)
        rc to bytes
    }

    private fun requirePackagedLauncher(refs: References): Path {
        val bundle = MacSecurityNative.cf.CFBundleGetMainBundle() ?: throw UnsupportedLauncher()
        val executable = MacSecurityNative.cf.CFBundleCopyExecutableURL(bundle) ?: throw UnsupportedLauncher()
        refs.retainCopied(executable)
        val bundlePath = ByteArray(4096)
        if (MacSecurityNative.cf.CFURLGetFileSystemRepresentation(executable, 1, bundlePath,
                NativeLong(bundlePath.size.toLong())) == 0.toByte()) throw UnsupportedLauncher()
        val processPath = ByteArray(4096)
        val count = proc.proc_pidpath(ProcessHandle.current().pid().toInt(), processPath, processPath.size)
        if (count <= 0 || count >= processPath.size) throw UnsupportedLauncher()
        val actual = Path.of(nulString(processPath)).toRealPath()
        val declared = Path.of(nulString(bundlePath)).toRealPath()
        val macos = actual.parent ?: throw UnsupportedLauncher()
        val contents = macos.parent ?: throw UnsupportedLauncher()
        val app = contents.parent ?: throw UnsupportedLauncher()
        if (!Files.isSameFile(actual, declared) || macos.fileName.toString() != "MacOS" ||
            contents.fileName.toString() != "Contents" || !app.fileName.toString().endsWith(".app") ||
            actual.fileName.toString().lowercase() in setOf("java", "javaw", "sh", "bash", "zsh", "python", "python3")) {
            throw UnsupportedLauncher()
        }
        return actual
    }

    private fun tokens(value: String): List<String> {
        val pattern = Regex("\"[^\"\\\\]*\"|[A-Za-z0-9._-]+|[\\[\\]=()]")
        var position = 0
        val tokens = mutableListOf<String>()
        for (match in pattern.findAll(value)) {
            check(value.substring(position, match.range.first).all { it.isWhitespace() })
            val token = match.value
            if (token != "(" && token != ")") tokens += token.removeSurrounding("\"")
            position = match.range.last + 1
        }
        check(value.substring(position).all { it.isWhitespace() })
        return tokens
    }

    private fun string(value: Pointer): String {
        check(MacSecurityNative.cf.CFGetTypeID(value) == MacSecurityNative.cf.CFStringGetTypeID())
        val length = MacSecurityNative.cf.CFStringGetLength(value).toLong()
        check(length in 0..8192)
        val bytes = ByteArray(length.toInt() * 4 + 1)
        check(MacSecurityNative.cf.CFStringGetCString(value, bytes, NativeLong(bytes.size.toLong()),
            0x08000100) != 0.toByte())
        return nulString(bytes)
    }

    private fun nulString(bytes: ByteArray): String {
        val length = bytes.indexOf(0)
        check(length >= 0)
        return Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes, 0, length)).toString()
    }

    private fun refused(code: SelfOwnedInstalledIdentityRefusalV2): SelfOwnedInstalledIdentityResultV2.Refused =
        SelfOwnedInstalledIdentityResultV2.Refused(code)

    private class UnsupportedLauncher : IllegalStateException()
    private class References : AutoCloseable {
        private val values = mutableListOf<Pointer>()
        fun retainCopied(value: Pointer): Pointer { values += value; return value }
        fun copy(operation: (PointerByReference) -> Int): Pointer {
            val output = PointerByReference()
            val status = operation(output)
            val result = output.value
            if (result != null) values += result
            check(status == 0 && result != null) { "Native signing observation failed ($status)" }
            return result
        }
        fun string(text: String): Pointer {
            val bytes = text.toByteArray(Charsets.UTF_8)
            return retainCopied(checkNotNull(MacSecurityNative.cf.CFStringCreateWithBytes(null, bytes,
                NativeLong(bytes.size.toLong()), 0x08000100, 0)))
        }
        override fun close() { values.asReversed().forEach { MacSecurityNative.cf.CFRelease(it) } }
    }
}

internal class MacVerifiedServiceContinuity internal constructor(
    val identity: SelfOwnedMacServiceIdentityV2,
    internal val pid: Int,
    cdHash: ByteArray,
    internal val launcherPath: Path,
) {
    private val cdHash: ByteArray = cdHash.copyOf()
    internal fun copyCdHash(): ByteArray = cdHash.copyOf()
    override fun toString(): String = "MacVerifiedServiceContinuity([REDACTED])"
}

internal class MacVerifiedUiContinuity internal constructor(
    val identity: SelfOwnedMacUiIdentityV2,
    internal val pid: Int,
    cdHash: ByteArray,
    internal val launcherPath: Path,
) {
    private val cdHash: ByteArray = cdHash.copyOf()
    internal fun copyCdHash(): ByteArray = cdHash.copyOf()
    override fun toString(): String = "MacVerifiedUiContinuity([REDACTED])"
}

internal interface MacProcessPath : Library {
    fun proc_pidpath(pid: Int, buffer: ByteArray, size: Int): Int
}

internal interface MacCsopsNative : Library {
    fun csops(pid: Int, ops: Int, useraddr: Pointer, usersize: NativeLong): Int
}
