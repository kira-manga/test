package com.ukkera.pos.app.ui

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Wave 10 P1-6 Plain-Language Terminology CI Gate.
 *
 * Scans EVERY Compose string resource referenced from production UI sources (`commonMain`,
 * `jvmMain`, `androidMain`, `iosMain`) and fails CI if developer, cryptography, database,
 * or internal-audit jargon leaks back into user-visible EN or AR copy.
 */
class Wave10PlainLanguageTerminologyTest {

    private fun locateAppsPosRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).canonicalFile
        while (dir != null) {
            if (File(dir, "ui/app/src/commonMain/composeResources/values").isDirectory) return dir
            if (File(dir, "apps/pos/ui/app/src/commonMain/composeResources/values").isDirectory) {
                return File(dir, "apps/pos")
            }
            dir = dir.parentFile
        }
        error("Could not locate apps/pos root from ${System.getProperty("user.dir")}")
    }

    private fun referencedResourceKeys(appsPosRoot: File): Set<String> {
        val keyRegex = Regex("""Res\.string\.([a-zA-Z0-9_]+)""")
        val used = linkedSetOf<String>()
        for (sourceSet in listOf("commonMain", "jvmMain", "androidMain", "iosMain")) {
            val dir = File(appsPosRoot, "ui/app/src/$sourceSet/kotlin")
            if (!dir.isDirectory) continue
            dir.walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .forEach { file ->
                    keyRegex.findAll(file.readText()).forEach { match ->
                        used += match.groupValues[1]
                    }
                }
        }
        return used
    }

    @Test
    fun zeroDeveloperOrCryptoJargonInReferencedUserVisibleStrings() {
        val appsPosRoot = locateAppsPosRoot()
        val referenced = referencedResourceKeys(appsPosRoot)
        assertTrue(referenced.isNotEmpty(), "Expected referenced Res.string keys across production UI source sets")

        val valuesDir = File(appsPosRoot, "ui/app/src/commonMain/composeResources/values")
        val xmlFiles = valuesDir.listFiles { f -> f.isFile && f.name.startsWith("strings") && f.name.endsWith(".xml") }
            ?.sortedBy { it.name }
            .orEmpty()
        assertTrue(xmlFiles.isNotEmpty(), "Expected strings*.xml files under $valuesDir")

        val bannedEnglish = Regex(
            """(?:UUIDs?|P2P|X25519|P-256|digests?|fingerprints?|ledger|HMAC|\bRPC\b|KeyStore|keystore|DPAPI|\bCNG\b|""" +
                """\bSQL\b|\battest\w*\b|encryption key|\bschema\b|native\s+(?:retention|evidence|file\s+host)|\bendpoint\b|""" +
                """custody|tenant|compaction|immutable|durable|durably|audit(?:ed|ing|s)?|""" +
                """\bv[12]\b|bounded batches|OS-isolated|\bin ms\b|\(ms\)|\bms\.|SHA-256|canonical|\bintents?\b|0700/0600|client journals?|""" +
                """payment-correction:|customer-receipt:|customer-receipt-event:|arrival2|\bType\s+[a-z][a-z0-9-]*:)""",
            RegexOption.IGNORE_CASE,
        )
        val bannedArabic = Regex(
            """(?:UUID|P2P|X25519|P-256|SHA-256|HMAC|\bRPC\b|KeyStore|DPAPI|\bCNG\b|OS-isolated|0700/0600|\bv[12]\b|""" +
                """\bSQL\b|\battest\w*\b|encryption key|\bschema\b|native\s+(?:retention|evidence|file\s+host)|\bendpoint\b|""" +
                """custody|immutable|مفتاح\s+تشفير|قاعدة\s+البيانات|""" +
                """مللي ثانية|سجل تدقيق|عهدة نقد|بصمة جذر الثقة|""" +
                """payment-correction:|customer-receipt:|customer-receipt-event:|arrival2|اكتب\s+[a-z][a-z0-9-]*:)""",
            RegexOption.IGNORE_CASE,
        )
        val bannedDeveloperSyntax = Regex(
            """(?:\b[a-z]+-[a-z]+:|\b[A-Z]{2,}_[A-Z0-9_]{2,}\b)""",
        )

        val dbf = DocumentBuilderFactory.newInstance()
        val violations = mutableListOf<String>()
        for (xml in xmlFiles) {
            val doc = dbf.newDocumentBuilder().parse(xml)
            val nodes = doc.getElementsByTagName("string")
            for (i in 0 until nodes.length) {
                val elem = nodes.item(i) as? org.w3c.dom.Element ?: continue
                val name = elem.getAttribute("name")
                if (name !in referenced) continue
                val value = elem.textContent.orEmpty()
                val regex = if (name.endsWith("_ar")) bannedArabic else bannedEnglish
                val hits = (regex.findAll(value) + bannedDeveloperSyntax.findAll(value))
                    .map { it.value }
                    .distinct()
                    .toList()
                if (hits.isNotEmpty()) {
                    violations += "${xml.name}:$name -> banned=${hits.joinToString(", ")} | value=\"$value\""
                }
            }
        }

        assertTrue(
            violations.isEmpty(),
            "Found ${violations.size} developer/crypto/audit jargon violation(s) in referenced UI strings:\n" +
                violations.take(30).joinToString("\n"),
        )
    }

    private fun extractKotlinStringLiterals(line: String): List<Pair<String, String>> {
        val results = mutableListOf<Pair<String, String>>()
        val n = line.length
        var i = 0
        while (i < n) {
            if (line[i] == '/' && i + 1 < n && line[i + 1] == '/') break
            if (line[i] == '"') {
                if (i + 2 < n && line.startsWith("\"\"\"", i)) {
                    val end = line.indexOf("\"\"\"", i + 3)
                    if (end < 0) break
                    i = end + 3
                    continue
                }
                val start = i
                i++
                val plain = StringBuilder()
                while (i < n) {
                    val ch = line[i]
                    if (ch == '\\' && i + 1 < n) {
                        plain.append(line[i]).append(line[i + 1])
                        i += 2
                    } else if (ch == '$' && i + 1 < n && line[i + 1] == '{') {
                        var depth = 1
                        i += 2
                        while (i < n && depth > 0) {
                            when (line[i]) {
                                '"' -> {
                                    i++
                                    while (i < n) {
                                        if (line[i] == '\\' && i + 1 < n) i += 2
                                        else if (line[i] == '"') { i++; break }
                                        else i++
                                    }
                                }
                                '{' -> { depth++; i++ }
                                '}' -> { depth--; i++ }
                                else -> i++
                            }
                        }
                    } else if (ch == '$' && i + 1 < n && (line[i + 1].isLetter() || line[i + 1] == '_')) {
                        i += 2
                        while (i < n && (line[i].isLetterOrDigit() || line[i] == '_')) i++
                    } else if (ch == '"') {
                        results += line.substring(start + 1, i) to plain.toString()
                        i++
                        break
                    } else {
                        plain.append(ch)
                        i++
                    }
                }
            } else {
                i++
            }
        }
        return results
    }

    @Test
    fun zeroDeveloperOrDatabaseJargonInGatewayUserVisibleNotices() {
        val appsPosRoot = locateAppsPosRoot()
        val gwRoot = File(appsPosRoot, "adapters/app-gateway/src/commonMain/kotlin")
        assertTrue(gwRoot.isDirectory, "Expected app-gateway commonMain directory at $gwRoot")

        // Exactly 10 verified entries: 7 frozen-test-asserted gateway strings + 3 internal require()/check() guards.
        val frozenAllowlist = setOf(
            // 1. Asserted by SupplierCashAncestryNativeSupportingTest / SupplierSupervisorNativeSupportingTest / FoodRefundSupervisorRefusalNativeSupportingTest
            "LocalFoodCashFinancialWorkflow.kt:SQL-only application",
            // 2. Asserted by ImmutableDocumentsAndMarkedReprintsNativeSupportingTest / ImmutableDocumentsLanClientRpcNativeSupportingTest
            "LocalImmutableDocumentWorkflow.kt:Rendered immutable document",
            // 3. Asserted by ManagerOriginalQuoteGatewaySlicesTest
            "LocalManagerOrderWorkflow.kt:prior collectors/cash custody and unresolved-payment facts are not supplied",
            // 4-6. Asserted by Pay10PaymentCorrectionUiFixture / Pay10ClassificationCorrectionGatewaySupportingTest
            "LocalPaymentCorrectionWorkflow.kt:Immutable attestation; classification is separate",
            "LocalPaymentCorrectionWorkflow.kt:Original attesting employee",
            "LocalPaymentCorrectionWorkflow.kt:Original submitted close — immutable",
            // 7. Asserted by NativeSupplierDisplay / FoodMenuCurrentSourceRestorationTest
            "LocalWorkflowMapping.kt:Save this immutable intent for separate submission.",
            // 8-10. Internal require()/check() guard messages (never rendered as user notices)
            "LocalSetupLanPlatform.kt:A business RPC workflow requires explicit device and actor custody actions",
            "LocalSetupLanPlatform.kt:The Host endpoint must be in the approved private LAN",
            "SetupNativeOwnership.kt:Original unreturned Client custody remains unconfirmed",
        )

        val bannedGateway = Regex(
            """(?:\bSQL\b|\battest\w*\b|encryption key|\bschema\b|native\s+(?:retention|evidence|file\s+host)|\bendpoint\b|""" +
                """custody|immutable|مفتاح\s+تشفير|قاعدة\s+البيانات|""" +
                """UUIDs?|SHA-256|canonical|\bJSON\b|customer-receipt:|customer-receipt-event:|payment-correction:|""" +
                """\bdurable\b|\bdurably\b|\baudit(?:ed|ing|s)?\b|\bv[12]\b)""",
            RegexOption.IGNORE_CASE,
        )

        val violations = mutableListOf<String>()
        gwRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .sortedBy { it.invariantSeparatorsPath }
            .forEach { file ->
                file.readLines().forEachIndexed { idx, line ->
                    val trimmed = line.trim()
                    if (trimmed.startsWith("//") || trimmed.startsWith("*") ||
                        trimmed.startsWith("import ") || trimmed.startsWith("package ") ||
                        "PosDiag." in line
                    ) return@forEachIndexed
                    extractKotlinStringLiterals(line).forEach { (raw, plain) ->
                        val hasArabic = plain.any { it in '\u0600'..'\u06FF' }
                        if (' ' !in plain && !hasArabic) return@forEach
                        val hits = bannedGateway.findAll(plain).map { it.value }.distinct().toList()
                        if (hits.isEmpty()) return@forEach
                        val allowed = frozenAllowlist.any { entry ->
                            val (allowedFile, needle) = entry.split(':', limit = 2)
                            file.name == allowedFile && raw.contains(needle)
                        }
                        if (!allowed) {
                            violations += "${file.name}:${idx + 1} -> banned=${hits.joinToString(", ")} | value=\"$raw\""
                        }
                    }
                }
            }

        assertTrue(
            violations.isEmpty(),
            "Found ${violations.size} developer/database/crypto jargon violation(s) in app-gateway commonMain notices:\n" +
                violations.take(30).joinToString("\n"),
        )
    }
}
