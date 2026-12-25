package com.ukkera.pos.app.ui

import com.ukkera.pos.diagnostics.PosDiag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private val androidStringCache = ConcurrentHashMap<String, String>()

private fun androidCacheKey(resource: StringResource): String =
    "${Locale.getDefault().toLanguageTag()}\u0000${resource.key}"

internal actual suspend fun prewarmPosStringResource(resource: StringResource) {
    val cacheKey = androidCacheKey(resource)
    if (androidStringCache.containsKey(cacheKey)) return
    try {
        val resolved = getString(resource)
        androidStringCache.putIfAbsent(cacheKey, resolved)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        PosDiag.error(
            component = "PosStrings",
            event = "prewarm_failed",
            message = "Failed to prewarm Android Compose string resource",
            fields = mapOf("key" to resource.key),
            error = failure,
        )
    }
}

internal actual fun resolvePosStringBlocking(resource: StringResource): String {
    val cacheKey = androidCacheKey(resource)
    androidStringCache[cacheKey]?.let { return it }
    val resolved = try {
        runBlocking { getString(resource) }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        PosDiag.error(
            component = "PosStrings",
            event = "resolve_failed",
            message = "Failed to resolve Android Compose string resource",
            fields = mapOf("key" to resource.key),
            error = failure,
        )
        return resource.key
    }
    return androidStringCache.putIfAbsent(cacheKey, resolved) ?: resolved
}
