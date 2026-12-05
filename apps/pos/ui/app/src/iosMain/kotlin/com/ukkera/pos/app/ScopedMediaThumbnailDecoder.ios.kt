package com.ukkera.pos.app

import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface

internal actual fun decodeBoundedScopedMediaThumbnail(
    bytes: ByteArray,
    contentType: String,
    maxDimensionPx: Int,
): DecodedScopedMediaThumbnail? {
    if (bytes.isEmpty() || !contentType.startsWith("image/", ignoreCase = true)) return null
    return runCatching {
        val decoded = Image.makeFromEncoded(bytes)
        try {
            val sourceWidth = decoded.width
            val sourceHeight = decoded.height
            val (targetWidth, targetHeight) = boundedThumbnailDimensions(
                sourceWidthPx = sourceWidth,
                sourceHeightPx = sourceHeight,
                maxDimensionPx = maxDimensionPx,
            ) ?: return null
            if (sourceWidth == targetWidth && sourceHeight == targetHeight) {
                return DecodedScopedMediaThumbnail(
                    bitmap = decoded.toComposeImageBitmap(),
                    sourceWidthPx = sourceWidth,
                    sourceHeightPx = sourceHeight,
                    thumbnailWidthPx = targetWidth,
                    thumbnailHeightPx = targetHeight,
                )
            }
            val surface = Surface.makeRasterN32Premul(targetWidth, targetHeight)
            try {
                val srcRect = Rect.makeWH(sourceWidth.toFloat(), sourceHeight.toFloat())
                val dstRect = Rect.makeWH(targetWidth.toFloat(), targetHeight.toFloat())
                surface.canvas.drawImageRect(decoded, srcRect, dstRect, SamplingMode.LINEAR, Paint(), true)
                val snapshot = surface.makeImageSnapshot()
                try {
                    DecodedScopedMediaThumbnail(
                        bitmap = snapshot.toComposeImageBitmap(),
                        sourceWidthPx = sourceWidth,
                        sourceHeightPx = sourceHeight,
                        thumbnailWidthPx = targetWidth,
                        thumbnailHeightPx = targetHeight,
                    )
                } finally {
                    snapshot.close()
                }
            } finally {
                surface.close()
            }
        } finally {
            decoded.close()
        }
    }.getOrNull()
}
