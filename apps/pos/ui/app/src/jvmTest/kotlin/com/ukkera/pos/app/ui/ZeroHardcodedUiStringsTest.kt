package com.ukkera.pos.app.ui

import org.junit.Test
import java.io.File
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.assertTrue

/**
 * Automated CI lint gate enforcing that production UI code in `:ui:design-system`, `:ui:app`,
 * and platform app shells (`:apps:desktop`, `:apps:android`, `:apps:ios`) sources user-facing
 * bilingual copy from Compose Multiplatform string resources (`Res.string.*`) rather than
 * inline hardcoded bilingual helper calls, multiline `if (arabic)` string branches, or legacy
 * ad-hoc bilingual helper functions.
 */
class ZeroHardcodedUiStringsTest {

    private fun locateAppsPosRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".").canonicalFile
        var dir: File? = cwd
        while (dir != null) {
            if (File(dir, "ui/app/src/commonMain/composeResources/values/strings.xml").isFile) {
                return dir
            }
            if (File(dir, "apps/pos/ui/app/src/commonMain/composeResources/values/strings.xml").isFile) {
                return File(dir, "apps/pos")
            }
            dir = dir.parentFile
        }
        error("Could not locate apps/pos root from working directory '$cwd'")
    }

    private fun productionUiKotlinFiles(appsPosRoot: File): List<File> {
        val roots = listOf(
            File(appsPosRoot, "ui/design-system/src"),
            File(appsPosRoot, "ui/app/src"),
            File(appsPosRoot, "apps/desktop/src"),
            File(appsPosRoot, "apps/android/src"),
            File(appsPosRoot, "apps/ios/src"),
        )
        return roots
            .filter { it.isDirectory }
            .flatMap { root ->
                root.walkTopDown()
                    .filter { file ->
                        if (!file.isFile || !file.name.endsWith(".kt")) return@filter false
                        val relative = file.relativeTo(appsPosRoot).path.replace('\\', '/')
                        !relative.contains("/build/") &&
                            !relative.contains("Test/") &&
                            !relative.contains("/test/")
                    }
                    .toList()
            }
            .sortedBy { it.path }
    }

    /** Replaces `//` and `/* ... */` comments with spaces/newlines while preserving line numbers. */
    private fun stripCommentsPreservingLines(source: String): String {
        val out = StringBuilder(source.length)
        var i = 0
        var blockDepth = 0
        var inString = false
        var inTriple = false
        var inChar = false
        while (i < source.length) {
            val ch = source[i]
            if (blockDepth > 0) {
                if (i + 1 < source.length && source[i] == '/' && source[i + 1] == '*') {
                    blockDepth++; out.append("  "); i += 2
                } else if (i + 1 < source.length && source[i] == '*' && source[i + 1] == '/') {
                    blockDepth--; out.append("  "); i += 2
                } else {
                    out.append(if (ch == '\n') '\n' else ' '); i += 1
                }
            } else if (inTriple) {
                if (i + 2 < source.length && source[i] == '"' && source[i + 1] == '"' && source[i + 2] == '"') {
                    inTriple = false; out.append("\"\"\""); i += 3
                } else {
                    out.append(ch); i += 1
                }
            } else if (inString) {
                if (ch == '\\' && i + 1 < source.length) {
                    out.append(ch).append(source[i + 1]); i += 2
                } else {
                    if (ch == '"') inString = false
                    out.append(ch); i += 1
                }
            } else if (inChar) {
                if (ch == '\\' && i + 1 < source.length) {
                    out.append(ch).append(source[i + 1]); i += 2
                } else {
                    if (ch == '\'') inChar = false
                    out.append(ch); i += 1
                }
            } else {
                if (i + 1 < source.length && source[i] == '/' && source[i + 1] == '/') {
                    while (i < source.length && source[i] != '\n') {
                        out.append(' '); i += 1
                    }
                } else if (i + 1 < source.length && source[i] == '/' && source[i + 1] == '*') {
                    blockDepth++; out.append("  "); i += 2
                } else if (i + 2 < source.length && source[i] == '"' && source[i + 1] == '"' && source[i + 2] == '"') {
                    inTriple = true; out.append("\"\"\""); i += 3
                } else if (ch == '"') {
                    inString = true; out.append(ch); i += 1
                } else if (ch == '\'') {
                    inChar = true; out.append(ch); i += 1
                } else {
                    out.append(ch); i += 1
                }
            }
        }
        return out.toString()
    }

    private fun lineNumberAt(text: String, offset: Int): Int =
        text.substring(0, offset.coerceIn(0, text.length)).count { it == '\n' } + 1

    @Test
    fun zeroInlineHardcodedBilingualCallsInProductionUiSources() {
        val appsPosRoot = locateAppsPosRoot()
        val files = productionUiKotlinFiles(appsPosRoot)
        assertTrue(files.isNotEmpty(), "Expected production UI Kotlin files under $appsPosRoot")

        val forbiddenHelperCall = Regex(
            """(?<!\.)\b(?:t|label|reportText|adminText|creationText|retailText|roleText|documentaryText|approvalText|identityText|creationInputText|policyText|passwordText|entryText|LocalText|BilingualText)\s*\(\s*(?:(?:en|ar|english|arabic)\s*=\s*)?""""
        )
        val forbiddenLegacyHelperDef = Regex(
            """\bfun\s+(?:t|label|reportText|adminText|creationText|retailText|roleText|documentaryText|approvalText|identityText|creationInputText|policyText|passwordText|entryText)\s*\([^)]*(?:en|english)\s*:\s*String[^)]*(?:ar|arabic)\s*:\s*String"""
        )
        val forbiddenInlineArabicBranch = Regex(
            """\bif\s*\(\s*(?:arabic|(?:presentation\.)?language\s*==\s*AppLanguage\.ARABIC)\s*\)\s*\{?\s*"[^"]*[\u0600-\u06FF][^"]*"\s*\}?\s*else\s*\{?\s*""""
        )
        val formattingAllowlist = setOf(
            "PosLanguage.kt",
            "PosFormatting.kt",
            "BilingualRtlAccessibility.kt",
            "RegisterDecimalMath.kt",
            "LocaleFormatting.kt",
        )

        val violations = mutableListOf<String>()
        for (file in files) {
            val relative = file.relativeTo(appsPosRoot).path.replace('\\', '/')
            val stripped = stripCommentsPreservingLines(file.readText())
            forbiddenHelperCall.findAll(stripped).forEach { match ->
                val line = lineNumberAt(stripped, match.range.first)
                val preview = match.value.replace('\n', ' ').take(100)
                violations += "$relative:$line: inline bilingual call -> $preview"
            }
            forbiddenLegacyHelperDef.findAll(stripped).forEach { match ->
                val line = lineNumberAt(stripped, match.range.first)
                val preview = match.value.replace('\n', ' ').take(100)
                violations += "$relative:$line: legacy ad-hoc bilingual helper definition -> $preview"
            }
            if (file.name !in formattingAllowlist) {
                forbiddenInlineArabicBranch.findAll(stripped).forEach { match ->
                    val line = lineNumberAt(stripped, match.range.first)
                    val preview = match.value.replace('\n', ' ').take(100)
                    violations += "$relative:$line: inline if(ARABIC) UI literal -> $preview"
                }
            }
        }

        assertTrue(
            violations.isEmpty(),
            "Found ${violations.size} hardcoded bilingual UI string violation(s). Move them into " +
                "composeResources/values/strings_*.xml and use posText / posResolvedText / posLocalText:\n" +
                violations.take(25).joinToString("\n"),
        )
    }

    @Test
    fun composeStringResourcesHaveCompleteEnglishArabicParityAndZeroDuplicates() {
        val appsPosRoot = locateAppsPosRoot()
        val valuesDir = File(appsPosRoot, "ui/app/src/commonMain/composeResources/values")
        val xmlFiles = valuesDir.listFiles { f -> f.isFile && f.name.endsWith(".xml") }
            ?.sortedBy { it.name }
            .orEmpty()
        assertTrue(xmlFiles.size >= 8, "Expected modular strings*.xml files in $valuesDir, found ${xmlFiles.size}")

        val factory = DocumentBuilderFactory.newInstance().apply {
            setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            isXIncludeAware = false
            isExpandEntityReferences = false
        }

        val entries = LinkedHashMap<String, String>()
        val duplicates = mutableListOf<String>()
        val emptyValues = mutableListOf<String>()
        val escapedQuotes = mutableListOf<String>()
        for (xmlFile in xmlFiles) {
            val doc = factory.newDocumentBuilder().parse(xmlFile)
            val nodes = doc.getElementsByTagName("string")
            for (i in 0 until nodes.length) {
                val node = nodes.item(i)
                val name = node.attributes?.getNamedItem("name")?.nodeValue ?: continue
                val value = node.textContent ?: ""
                if (entries.put(name, value) != null) {
                    duplicates += "${xmlFile.name}:$name"
                }
                if (value.isEmpty()) {
                    emptyValues += "${xmlFile.name}:$name"
                }
                if (value.contains("\\'") || value.contains("\\\"")) {
                    escapedQuotes += "${xmlFile.name}:$name -> ${value.take(80)}"
                }
            }
        }

        assertTrue(duplicates.isEmpty(), "Duplicate XML string keys found: ${duplicates.take(20)}")
        assertTrue(emptyValues.isEmpty(), "Empty XML string values found: ${emptyValues.take(20)}")
        assertTrue(
            escapedQuotes.isEmpty(),
            "Compose Multiplatform XML strings must not contain Android-style \\' or \\\" escapes " +
                "(Compose renders the backslash literally): ${escapedQuotes.take(20)}",
        )

        val missingPairs = mutableListOf<String>()
        for (key in entries.keys) {
            if (key.endsWith("_en") && (key.removeSuffix("_en") + "_ar") !in entries) {
                missingPairs += "Missing Arabic pair for $key"
            }
            if (key.endsWith("_ar") && (key.removeSuffix("_ar") + "_en") !in entries) {
                missingPairs += "Missing English pair for $key"
            }
        }
        assertTrue(missingPairs.isEmpty(), "Mismatched EN/AR resource pairs:\n${missingPairs.take(20).joinToString("\n")}")

        val refRegex = Regex("""\bRes\.string\.([a-zA-Z0-9_]+)\b""")
        val missingRefs = mutableListOf<String>()
        for (file in productionUiKotlinFiles(appsPosRoot)) {
            val relative = file.relativeTo(appsPosRoot).path.replace('\\', '/')
            refRegex.findAll(file.readText()).forEach { match ->
                val key = match.groupValues[1]
                if (key !in entries) {
                    missingRefs += "$relative -> Res.string.$key"
                }
            }
        }
        assertTrue(
            missingRefs.isEmpty(),
            "Found ${missingRefs.size} unresolved Res.string.* reference(s):\n${missingRefs.take(20).joinToString("\n")}",
        )
    }
}
