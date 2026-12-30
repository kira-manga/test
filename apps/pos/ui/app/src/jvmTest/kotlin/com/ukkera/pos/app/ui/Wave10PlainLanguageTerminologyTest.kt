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
                """attestations?|attested|custody|tenant|compaction|immutable|durable|durably|audit(?:ed|ing|s)?|""" +
                """\bv[12]\b|bounded batches|OS-isolated|\bin ms\b|\(ms\)|\bms\.|SHA-256|canonical|\bintents?\b|0700/0600|client journals?|""" +
                """payment-correction:|customer-receipt:|customer-receipt-event:|arrival2|\bType\s+[a-z][a-z0-9-]*:)""",
            RegexOption.IGNORE_CASE,
        )
        val bannedArabic = Regex(
            """(?:UUID|P2P|X25519|P-256|SHA-256|HMAC|\bRPC\b|KeyStore|DPAPI|\bCNG\b|OS-isolated|0700/0600|\bv[12]\b|""" +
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
}
