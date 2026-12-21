package com.ukkera.pos.app.ui

import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

internal actual fun resolvePosStringBlocking(resource: StringResource): String =
    runBlocking { getString(resource) }

internal actual fun resolvePosStringBlocking(resource: StringResource, vararg args: Any): String =
    if (args.isEmpty()) {
        runBlocking { getString(resource) }
    } else {
        runBlocking { getString(resource, *args) }
    }
