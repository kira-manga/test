package com.ukkera.pos.app.ui

import androidx.compose.runtime.Composable
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.createRouteCheckpointLock
import com.ukkera.pos.app.training.BilingualText
import com.ukkera.pos.diagnostics.PosDiag
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/**
 * Paired English and Arabic Compose Multiplatform string resources so instant in-app
 * EN <-> AR switching works synchronously on Desktop, Android, and iOS without mutating
 * the host OS/process locale.
 */
public data class PosStringPair(
    val en: StringResource,
    val ar: StringResource,
)

private fun normalizeFormatArgs(args: Array<out Any?>): Array<Any> =
    Array(args.size) { index -> args[index] ?: "null" }

@Composable
public fun posText(en: StringResource, ar: StringResource): String =
    stringResource(if (LocalAppLanguage.current == AppLanguage.ARABIC) ar else en)

@Composable
public fun posText(en: StringResource, ar: StringResource, vararg args: Any?): String =
    stringResource(if (LocalAppLanguage.current == AppLanguage.ARABIC) ar else en, *normalizeFormatArgs(args))

@Composable
public fun posText(pair: PosStringPair): String =
    posText(pair.en, pair.ar)

@Composable
public fun posText(pair: PosStringPair, vararg args: Any?): String =
    posText(pair.en, pair.ar, *args)

/**
 * Resolves a paired Compose string resource outside `@Composable` scopes (e.g., controllers,
 * hardware receipt feedback, native camera overlays, and frozen test fixtures).
 */
public fun posResolvedText(language: AppLanguage, en: StringResource, ar: StringResource): String =
    resolvePosStringBlocking(if (language == AppLanguage.ARABIC) ar else en)

public fun posResolvedText(
    language: AppLanguage,
    en: StringResource,
    ar: StringResource,
    vararg args: Any?,
): String = resolvePosStringBlocking(if (language == AppLanguage.ARABIC) ar else en, *normalizeFormatArgs(args))

public fun posLocalText(en: StringResource, ar: StringResource): LocalText =
    LocalText(
        english = resolvePosStringBlocking(en),
        arabic = resolvePosStringBlocking(ar),
    )

public fun posLocalText(en: StringResource, ar: StringResource, vararg args: Any?): LocalText {
    val normalized = normalizeFormatArgs(args)
    return LocalText(
        english = resolvePosStringBlocking(en, *normalized),
        arabic = resolvePosStringBlocking(ar, *normalized),
    )
}

public fun posBilingualText(en: StringResource, ar: StringResource): BilingualText =
    BilingualText(
        en = resolvePosStringBlocking(en),
        ar = resolvePosStringBlocking(ar),
    )

public fun posBilingualText(en: StringResource, ar: StringResource, vararg args: Any?): BilingualText {
    val normalized = normalizeFormatArgs(args)
    return BilingualText(
        en = resolvePosStringBlocking(en, *normalized),
        ar = resolvePosStringBlocking(ar, *normalized),
    )
}

/** Formats a combined EN + AR label for OS-level dialogs/providers that do not track in-app language. */
public fun posCombinedBilingual(
    en: StringResource,
    ar: StringResource,
    separator: String = " / ",
): String = "${resolvePosStringBlocking(en)}$separator${resolvePosStringBlocking(ar)}"

private val posStringCacheLock = createRouteCheckpointLock()
private val posStringCache = HashMap<String, String>()
private var posStringCacheLoads: Long = 0L

internal expect fun currentPosStringLocaleTag(): String

internal expect fun resolvePosStringPlatformBlocking(resource: StringResource): String

private fun posStringCacheKey(resource: StringResource): String =
    "${currentPosStringLocaleTag()}\u0000${resource.key}"

internal suspend fun prewarmPosStringResource(resource: StringResource) {
    val cacheKey = posStringCacheKey(resource)
    if (posStringCacheLock.withLock { posStringCache.containsKey(cacheKey) }) return
    try {
        val resolved = getString(resource)
        posStringCacheLock.withLock {
            if (!posStringCache.containsKey(cacheKey)) {
                posStringCache[cacheKey] = resolved
                posStringCacheLoads += 1L
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        PosDiag.error(
            component = "PosStrings",
            event = "prewarm_failed",
            message = "Failed to prewarm Compose string resource",
            fields = mapOf("key" to resource.key),
            error = failure,
        )
    }
}

internal fun resolvePosStringBlocking(resource: StringResource): String {
    val cacheKey = posStringCacheKey(resource)
    posStringCacheLock.withLock { posStringCache[cacheKey] }?.let { return it }
    val resolved = try {
        resolvePosStringPlatformBlocking(resource)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        PosDiag.error(
            component = "PosStrings",
            event = "resolve_failed",
            message = "Failed to resolve Compose string resource",
            fields = mapOf("key" to resource.key),
            error = failure,
        )
        return resource.key
    }
    return posStringCacheLock.withLock {
        val existing = posStringCache[cacheKey]
        if (existing != null) {
            existing
        } else {
            posStringCache[cacheKey] = resolved
            posStringCacheLoads += 1L
            resolved
        }
    }
}

internal fun posStringCacheLoadCountForTest(): Long =
    posStringCacheLock.withLock { posStringCacheLoads }

internal fun clearPosStringCacheForTest() {
    posStringCacheLock.withLock {
        posStringCache.clear()
        posStringCacheLoads = 0L
    }
}

internal fun resolvePosStringBlocking(resource: StringResource, vararg args: Any): String {
    val template = resolvePosStringBlocking(resource)
    return if (args.isEmpty()) template else formatPosResourceArgs(template, args)
}

internal fun formatPosResourceArgs(template: String, args: Array<out Any>): String {
    if (args.isEmpty() || !template.contains('%')) return template
    val out = StringBuilder(template.length + args.size * 8)
    var nextSequential = 0
    var i = 0
    val len = template.length
    while (i < len) {
        val ch = template[i]
        if (ch != '%' || i + 1 >= len) {
            out.append(ch)
            i += 1
            continue
        }
        val next = template[i + 1]
        when {
            next == '%' -> {
                out.append('%')
                i += 2
            }
            next == 's' || next == 'd' -> {
                if (nextSequential in args.indices) {
                    out.append(args[nextSequential].toString())
                    nextSequential += 1
                } else {
                    out.append('%').append(next)
                }
                i += 2
            }
            next in '0'..'9' -> {
                var j = i + 1
                while (j < len && template[j] in '0'..'9') {
                    j += 1
                }
                if (j + 1 < len && template[j] == '$' && (template[j + 1] == 's' || template[j + 1] == 'd')) {
                    val position = template.substring(i + 1, j).toIntOrNull()
                    val index = if (position != null && position >= 1) position - 1 else -1
                    if (index in args.indices) {
                        out.append(args[index].toString())
                    } else {
                        out.append(template.substring(i, j + 2))
                    }
                    i = j + 2
                } else {
                    out.append('%')
                    i += 1
                }
            }
            else -> {
                out.append('%')
                i += 1
            }
        }
    }
    return out.toString()
}
