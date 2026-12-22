package com.ukkera.pos.app.ui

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

internal actual fun resolvePosStringBlocking(resource: StringResource): String {
    val cacheKey = jvmCacheKey(resource)
    jvmStringCache[cacheKey]?.let { return it }
    val resolved = runBlocking { getString(resource) }
    jvmStringCacheLoads.incrementAndGet()
    return jvmStringCache.putIfAbsent(cacheKey, resolved) ?: resolved
}

internal fun jvmPosStringCacheLoadCountForTest(): Long = jvmStringCacheLoads.get()

internal fun clearJvmPosStringCacheForTest() {
    jvmStringCache.clear()
    jvmStringCacheLoads.set(0L)
}
