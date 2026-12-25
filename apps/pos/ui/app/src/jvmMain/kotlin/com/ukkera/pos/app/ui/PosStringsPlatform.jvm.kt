package com.ukkera.pos.app.ui

import com.ukkera.pos.diagnostics.PosDiag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

private val jvmStringCache = ConcurrentHashMap<String, String>()
private val jvmStringCacheLoads = AtomicLong(0L)

private fun currentJvmLocaleTag(): String = Locale.getDefault().toLanguageTag()

private fun jvmCacheKey(resource: StringResource): String = "${currentJvmLocaleTag()}\u0000${resource.key}"

internal actual suspend fun prewarmPosStringResource(resource: StringResource) {
    val cacheKey = jvmCacheKey(resource)
    if (jvmStringCache.containsKey(cacheKey)) return
    try {
        val resolved = getString(resource)
        if (jvmStringCache.putIfAbsent(cacheKey, resolved) == null) {
            jvmStringCacheLoads.incrementAndGet()
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        PosDiag.error(
            component = "PosStrings",
            event = "prewarm_failed",
            message = "Failed to prewarm JVM Compose string resource",
            fields = mapOf("key" to resource.key),
            error = failure,
        )
    }
}

internal actual fun resolvePosStringBlocking(resource: StringResource): String {
    val cacheKey = jvmCacheKey(resource)
    jvmStringCache[cacheKey]?.let { return it }
    val resolved = try {
        runBlocking { getString(resource) }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        PosDiag.error(
            component = "PosStrings",
            event = "resolve_failed",
            message = "Failed to resolve JVM Compose string resource",
            fields = mapOf("key" to resource.key),
            error = failure,
        )
        return resource.key
    }
    jvmStringCacheLoads.incrementAndGet()
    return jvmStringCache.putIfAbsent(cacheKey, resolved) ?: resolved
}

internal fun jvmPosStringCacheLoadCountForTest(): Long = jvmStringCacheLoads.get()

internal fun clearJvmPosStringCacheForTest() {
    jvmStringCache.clear()
    jvmStringCacheLoads.set(0L)
}
