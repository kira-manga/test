package com.ukkera.pos.app.ui

import com.ukkera.pos.diagnostics.PosDiag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import platform.Foundation.NSLocale
import platform.Foundation.NSRecursiveLock
import platform.Foundation.preferredLanguages

private val iosStringCacheLock = NSRecursiveLock()
private val iosStringCache = HashMap<String, String>()

private inline fun <T> NSRecursiveLock.withCacheLock(block: () -> T): T {
    lock()
    return try {
        block()
    } finally {
        unlock()
    }
}

private fun currentIosLocaleTag(): String =
    (NSLocale.preferredLanguages.firstOrNull() as? String)
        ?.takeIf { it.isNotEmpty() }
        ?: "en"

private fun iosCacheKey(resource: StringResource): String =
    "${currentIosLocaleTag()}\u0000${resource.key}"

internal actual suspend fun prewarmPosStringResource(resource: StringResource) {
    val cacheKey = iosCacheKey(resource)
    if (iosStringCacheLock.withCacheLock { iosStringCache.containsKey(cacheKey) }) return
    try {
        val resolved = getString(resource)
        iosStringCacheLock.withCacheLock {
            if (!iosStringCache.containsKey(cacheKey)) {
                iosStringCache[cacheKey] = resolved
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        PosDiag.error(
            component = "PosStrings",
            event = "prewarm_failed",
            message = "Failed to prewarm iOS Compose string resource",
            fields = mapOf("key" to resource.key),
            error = failure,
        )
    }
}

internal actual fun resolvePosStringBlocking(resource: StringResource): String {
    val cacheKey = iosCacheKey(resource)
    iosStringCacheLock.withCacheLock {
        iosStringCache[cacheKey]
    }?.let { return it }
    val resolved = try {
        runBlocking { getString(resource) }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        PosDiag.error(
            component = "PosStrings",
            event = "resolve_failed",
            message = "Failed to resolve iOS Compose string resource",
            fields = mapOf("key" to resource.key),
            error = failure,
        )
        return resource.key
    }
    return iosStringCacheLock.withCacheLock {
        iosStringCache.getOrPut(cacheKey) { resolved }
    }
}
