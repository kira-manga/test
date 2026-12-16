package com.ukkera.pos.app

import com.ukkera.pos.app.navigation.AppNavigator

/**
 * Shared route-only checkpoint bounds and UTF-8 validation across Android, Desktop, and iOS (#40, #199).
 */
public object PrivateRouteCheckpointCodec {
    public const val DIR_NAME: String = "private-nav-v1"
    public const val FILE_NAME: String = "route-checkpoint.v1.json"
    public const val MAX_BYTES: Int = AppNavigator.MAX_CHECKPOINT_CHARS * 4

    public fun encodeValidatedBytes(encoded: String): ByteArray? {
        if (encoded.isEmpty() || encoded.length > AppNavigator.MAX_CHECKPOINT_CHARS) return null
        val bytes = encoded.encodeToByteArray()
        return if (bytes.isEmpty() || bytes.size > MAX_BYTES) null else bytes
    }

    public fun decodeValidatedText(bytes: ByteArray): String? {
        if (bytes.isEmpty() || bytes.size > MAX_BYTES) return null
        val text = bytes.decodeToString()
        return if (text.isEmpty() || text.length > AppNavigator.MAX_CHECKPOINT_CHARS) null else text
    }
}
