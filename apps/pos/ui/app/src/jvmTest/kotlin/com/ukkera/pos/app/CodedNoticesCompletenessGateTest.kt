package com.ukkera.pos.app

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

class CodedNoticesCompletenessGateTest {
    // Tokenize before balancing calls. Strings and comments cannot create fake calls.
    private val lexer = Regex("""//[^\n]*|/\*[\s\S]*?\*/|"{3}[\s\S]*?"{3}|"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|\w+|[^\s]""")
    private val code = Regex(""""POS-[A-Z]{2,8}-\d{2,3}"""")
    private val presentationCode = Regex(""""POS-[A-Z]{2,8}-\d{3}"""")
    private val screen = Regex(""""[a-zA-Z][a-zA-Z0-9_.-]*"""")

    internal fun violations(files: Map<String, String>): List<String> = buildList {
        if (files.isEmpty()) add("No production sources")
        val seen = mutableMapOf<String, String>()
        for ((path, source) in files) {
            val names = mutableSetOf("Notice", "PosProblemBanner", "PosProblem")
            Regex("""import\s+[\w.]+\.(Notice|PosProblemBanner|PosProblem)\s+as\s+(\w+)""")
                .findAll(source).forEach { names.add(it.groupValues[2]) }
            val tokens = lexer.findAll(source).map { it.value }
                .filterNot { it.startsWith("//") || it.startsWith("/*") }.toList()
            if (tokens.any { "UNCODED" in it }) add("$path fallback")
            // A reference would let a caller supply caution/error/code where no call is visible.
            for (i in 2 until tokens.size) if (tokens[i] in names && tokens[i - 1] == ":" && tokens[i - 2] == ":" &&
                tokens.getOrNull(i + 1) != ".") add("$path notice reference at token $i")
            handBuiltProblems(path, source).forEach(::add)
            for (i in tokens.indices) {
                val name = tokens[i]
                if (name !in names || tokens.getOrNull(i + 1) != "(" ||
                    tokens.getOrNull(i - 1) in listOf("fun", "class")) continue
                var depth = 1
                var start = i + 2
                val args = mutableListOf<List<String>>()
                for (j in start until tokens.size) {
                    when (tokens[j]) {
                        "(", "[", "{" -> depth++
                        ")", "]", "}" -> depth--
                    }
                    if (depth == 0 || depth == 1 && tokens[j] == ",") {
                        if (j > start) args.add(tokens.subList(start, j))
                        start = j + 1
                    }
                    if (depth == 0) break
                }
                val named = args.filter { it.getOrNull(1) == "=" }
                    .associate { it.first() to it.drop(2).joinToString("") }
                val plain = name == "Notice" || source.contains("Notice as $name")
                if (plain && "caution" !in named && "error" !in named &&
                    args.drop(2).all { it.getOrNull(1) == "=" }) continue
                // This is the sole forwarding adapter. Its typed input is checked at construction.
                if (path.endsWith("/PosProblems.kt") && name == "Notice" &&
                    named["code"] == "problem.code" && named["screen"] == "problem.screen") continue
                if (name == "PosProblemBanner" && args.firstOrNull()?.firstOrNull() == "PosProblem") continue
                val id = named["code"].orEmpty()
                if (!code.matches(id) || !screen.matches(named["screen"].orEmpty())) {
                    add("$path invalid notice at token $i")
                    continue
                }
                // Two-digit codes belong to the shared service-problem formatter, never to one screen.
                if (!presentationCode.matches(id)) add("$path shared code $id used by one notice")
                val message = named["text"] ?: named["message"] ?: args.first().joinToString("")
                val previous = seen.put(id, message)
                if (previous != null && previous != message) add("$path duplicate $id")
            }
        }
    }

    /** A warning panel drawn without [Notice] must still report a code from the same function. */
    private fun handBuiltProblems(path: String, source: String): List<String> {
        if (path.endsWith("/PosPrimitives.kt")) return emptyList() // Declares Notice itself.
        return source.split("\n}\n").filter { body ->
            problemSurface.containsMatchIn(body) && "Glyph.WARNING" in body && !reported.containsMatchIn(body)
        }.map { "$path hand-built problem in ${functionName.findAll(it).lastOrNull()?.groupValues?.get(1)}" }
    }
    private val problemSurface = Regex("""\b(AmberSurface|ErrorSurface|errorContainer)\b|status\.(warning|danger)\.surface""")
    private val reported = Regex("""\b(PosProblemTelemetry|PosUiNoticeCodes)\b""")
    private val functionName = Regex("""fun (?:\w+\.)?(\w+)\(""")

    @Test fun productionSourcesAreCoded() {
        val root = generateSequence(File(System.getProperty("user.dir")).canonicalFile) { it.parentFile }
            .flatMap { sequenceOf(it, it.resolve("ui"), it.resolve("apps/pos/ui")) }
            .first { it.resolve("design-system/src").isDirectory && it.resolve("app/src").isDirectory }
        val files = root.walkTopDown().onEnter { it.name !in setOf("build", ".gradle", ".git") }
            .filter { it.isFile && it.extension == "kt" && "/src/" in it.invariantSeparatorsPath &&
                !it.invariantSeparatorsPath.substringAfter("/src/").substringBefore('/').contains("test", true) }
            .associate { it.invariantSeparatorsPath to it.readText() }
        val failures = violations(files)
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    @Test fun fixtures() {
        fun scan(text: String) = violations(mapOf("Sample.kt" to text))
        val valid = """Notice(text = copy(key(1, 2)), caution = true,
            code = "POS-SET-001", screen = "setup")"""
        assertTrue(scan(valid).isEmpty())
        assertTrue(scan(valid + valid).isEmpty())
        assertTrue(scan(valid + valid.replace("copy", "another")).isNotEmpty())
        assertTrue(scan(valid.replace("setup", " ")).isNotEmpty())
        assertTrue(scan(valid.replace("001", "x")).isNotEmpty())
        assertTrue(scan("import x.Notice as N\nN(f(1,2), error = true)").isNotEmpty())
        assertTrue(scan("PosProblemBanner(message = value)").isNotEmpty())
        assertTrue(scan("Notice(value, error = true)").isNotEmpty())
        assertTrue(scan("Notice(value)").isEmpty())
        assertTrue(scan("Notice(value, Modifier, info = true)").isEmpty())
        assertTrue(scan("Notice(value, Modifier, true)").isNotEmpty())
        assertTrue(scan("Notice(value, Modifier, problem != null)").isNotEmpty())
        assertTrue(scan("Notice(value, caution = failed)").isNotEmpty())
        assertTrue(scan("Notice(value, caution = failed, code = codeFor(problem), screen = \"setup\")").isNotEmpty())
        assertTrue(scan("Notice(value, caution = true, code = \"POS-SET-001\", screen = name)").isNotEmpty())
        assertTrue(scan("Notice(value, caution = true, code = \"POS-SYS-01\", screen = \"setup\")").isNotEmpty())
        assertTrue(scan("PosProblemBanner(problem)").isNotEmpty())
        assertTrue(scan("PosProblem(code, \"setup\", severity, message)").isNotEmpty())
        assertTrue(scan("val show = ::Notice").isNotEmpty())
        val panel = "fun Panel() { Surface(color = AmberSurface) { PosIcon(Glyph.WARNING) } }"
        assertTrue(scan(panel).isNotEmpty())
        assertTrue(scan(panel.replace("Surface(color", "PosProblemTelemetry(p); Surface(color")).isEmpty())
        assertTrue(scan("val fallback = \"UNCODED\"").isNotEmpty())
        assertTrue(violations(emptyMap()).isNotEmpty())
    }
}
