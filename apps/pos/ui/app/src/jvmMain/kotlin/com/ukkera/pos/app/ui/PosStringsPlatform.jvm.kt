package com.ukkera.pos.app.ui

import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import java.util.concurrent.ConcurrentHashMap

private val jvmStringCache = ConcurrentHashMap<String, String>()

internal actual fun resolvePosStringBlocking(resource: StringResource): String =
    jvmStringCache.computeIfAbsent(resource.key) {
        runBlocking { getString(resource) }
    }

internal actual fun resolvePosStringBlocking(resource: StringResource, vararg args: Any): String =
    if (args.isEmpty()) {
        resolvePosStringBlocking(resource)
    } else {
        runBlocking { getString(resource, *args) }
    }
