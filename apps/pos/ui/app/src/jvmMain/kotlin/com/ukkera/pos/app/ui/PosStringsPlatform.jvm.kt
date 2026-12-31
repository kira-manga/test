package com.ukkera.pos.app.ui

import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import java.util.Locale

internal actual fun currentPosStringLocaleTag(): String = Locale.getDefault().toLanguageTag()

internal actual fun resolvePosStringPlatformBlocking(resource: StringResource): String =
    runBlocking { getString(resource) }

internal fun jvmPosStringCacheLoadCountForTest(): Long = posStringCacheLoadCountForTest()

internal fun clearJvmPosStringCacheForTest() = clearPosStringCacheForTest()
