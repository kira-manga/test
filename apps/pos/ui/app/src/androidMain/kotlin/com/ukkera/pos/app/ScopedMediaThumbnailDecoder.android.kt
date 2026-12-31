package com.ukkera.pos.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.asImageBitmap

internal actual fun decodeBoundedScopedMediaThumbnail(
    bytes: ByteArray,
    contentType: String,
    maxDimensionPx: Int,
): DecodedScopedMediaThumbnail? {
    if (bytes.isEmpty() || !contentType.startsWith("image/", ignoreCase = true)) return null
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val sourceWidth = bounds.outWidth
        val sourceHeight = bounds.outHeight
        val (targetWidth, targetHeight) = boundedThumbnailDimensions(
            sourceWidthPx = sourceWidth,
            sourceHeightPx = sourceHeight,
            maxDimensionPx = maxDimensionPx,
        ) ?: return null
        var sampleSize = 1
        while (sourceWidth / (sampleSize * 2) >= targetWidth &&
            sourceHeight / (sampleSize * 2) >= targetHeight
        ) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return null
        val bounded = if (decoded.width == targetWidth && decoded.height == targetHeight) {
            decoded
        } else {
            val scaled = try {
                Bitmap.createScaledBitmap(decoded, targetWidth, targetHeight, true)
            } catch (failure: Throwable) {
                decoded.recycle()
                throw failure
            }
            if (scaled !== decoded) decoded.recycle()
            scaled
        }
        DecodedScopedMediaThumbnail(
            bitmap = bounded.asImageBitmap(),
            sourceWidthPx = sourceWidth,
            sourceHeightPx = sourceHeight,
            thumbnailWidthPx = bounded.width,
            thumbnailHeightPx = bounded.height,
        )
    }.getOrNull()
}
