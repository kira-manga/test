package com.ukkera.pos.app.ui

import androidx.compose.runtime.Composable
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.training.BilingualText
import org.jetbrains.compose.resources.StringResource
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

internal expect fun resolvePosStringBlocking(resource: StringResource): String

internal expect fun resolvePosStringBlocking(resource: StringResource, vararg args: Any): String

internal fun formatPosResourceArgs(template: String, args: Array<out Any>): String {
    if (args.isEmpty()) return template
    val pattern = Regex("""%(\d+)\$[sd]""")
    return pattern.replace(template) { match ->
        val index = match.groupValues[1].toIntOrNull()?.minus(1) ?: return@replace match.value
        if (index in args.indices) args[index].toString() else match.value
    }
}
