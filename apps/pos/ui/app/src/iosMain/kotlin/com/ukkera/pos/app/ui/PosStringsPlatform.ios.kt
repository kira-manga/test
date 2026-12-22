package com.ukkera.pos.app.ui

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
        ?: NSLocale.currentLocale.languageCode

internal actual fun resolvePosStringBlocking(resource: StringResource): String {
    val cacheKey = "${currentIosLocaleTag()}\u0000${resource.key}"
    iosStringCacheLock.withCacheLock {
        iosStringCache[cacheKey]
    }?.let { return it }
    val resolved = runBlocking { getString(resource) }
    return iosStringCacheLock.withCacheLock {
        iosStringCache.getOrPut(cacheKey) { resolved }
    }
}
