package com.ukkera.pos.app.ui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

private val androidStringCache = ConcurrentHashMap<String, String>()

private val hostXmlFallbackStrings: Map<String, String> by lazy {
    val candidates = listOf(
        File("src/commonMain/composeResources/values"),
        File("ui/app/src/commonMain/composeResources/values"),
        File("apps/pos/ui/app/src/commonMain/composeResources/values"),
    )
    val valuesDir = candidates.firstOrNull { it.isDirectory } ?: return@lazy emptyMap()
    val result = LinkedHashMap<String, String>()
    val factory = DocumentBuilderFactory.newInstance().apply {
        setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        setFeature("http://xml.org/sax/features/external-general-entities", false)
        setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        isXIncludeAware = false
        isExpandEntityReferences = false
    }
    valuesDir.listFiles { file -> file.isFile && file.name.endsWith(".xml") }
        ?.sortedBy { it.name }
        ?.forEach { xmlFile ->
            val doc = factory.newDocumentBuilder().parse(xmlFile)
            val nodes = doc.getElementsByTagName("string")
            for (index in 0 until nodes.length) {
                val node = nodes.item(index)
                val name = node.attributes?.getNamedItem("name")?.nodeValue ?: continue
                result[name] = unescapeAndroidXmlString(node.textContent ?: "")
            }
        }
    result
}

private fun unescapeAndroidXmlString(raw: String): String {
    val trimmed = if (raw.length >= 2 && raw.startsWith('"') && raw.endsWith('"')) {
        raw.substring(1, raw.length - 1)
    } else {
        raw
    }
    val out = StringBuilder(trimmed.length)
    var i = 0
    while (i < trimmed.length) {
        val ch = trimmed[i]
        if (ch == '\\' && i + 1 < trimmed.length) {
            when (val next = trimmed[i + 1]) {
                'n' -> { out.append('\n'); i += 2 }
                't' -> { out.append('\t'); i += 2 }
                '\'' -> { out.append('\''); i += 2 }
                '"' -> { out.append('"'); i += 2 }
                '\\' -> { out.append('\\'); i += 2 }
                '@' -> { out.append('@'); i += 2 }
                '?' -> { out.append('?'); i += 2 }
                'u' -> {
                    if (i + 5 < trimmed.length) {
                        val hex = trimmed.substring(i + 2, i + 6).toIntOrNull(16)
                        if (hex != null) {
                            out.append(hex.toChar())
                            i += 6
                            continue
                        }
                    }
                    out.append(ch); i += 1
                }
                else -> { out.append(next); i += 2 }
            }
        } else {
            out.append(ch); i += 1
        }
    }
    return out.toString()
}

internal actual fun resolvePosStringBlocking(resource: StringResource): String =
    androidStringCache.computeIfAbsent(resource.key) {
        try {
            runBlocking { getString(resource) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            hostXmlFallbackStrings[resource.key]
                ?: error("Missing Compose string resource '${resource.key}'")
        }
    }

internal actual fun resolvePosStringBlocking(resource: StringResource, vararg args: Any): String {
    if (args.isEmpty()) return resolvePosStringBlocking(resource)
    return try {
        runBlocking { getString(resource, *args) }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        val template = resolvePosStringBlocking(resource)
        formatPosResourceArgs(template, args)
    }
}
