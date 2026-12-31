package com.ukkera.pos.app.ui

import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import platform.Foundation.NSLocale
import platform.Foundation.preferredLanguages

internal actual fun currentPosStringLocaleTag(): String =
    (NSLocale.preferredLanguages.firstOrNull() as? String)
        ?.takeIf { it.isNotEmpty() }
        ?: "en"

internal actual fun resolvePosStringPlatformBlocking(resource: StringResource): String =
    runBlocking { getString(resource) }
