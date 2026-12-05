package com.ukkera.pos.app

import androidx.compose.ui.graphics.ImageBitmap
import kotlin.math.max
import kotlin.math.roundToInt

internal const val SCOPED_MEDIA_THUMBNAIL_MAX_DIMENSION_PX: Int = 512
internal const val SCOPED_MEDIA_THUMBNAIL_MAX_PIXELS: Long = 16L * 1024L * 1024L

internal data class DecodedScopedMediaThumbnail(
    val bitmap: ImageBitmap,
    val sourceWidthPx: Int,
    val sourceHeightPx: Int,
    val thumbnailWidthPx: Int,
    val thumbnailHeightPx: Int,
)

internal fun boundedThumbnailDimensions(
    sourceWidthPx: Int,
    sourceHeightPx: Int,
    maxDimensionPx: Int = SCOPED_MEDIA_THUMBNAIL_MAX_DIMENSION_PX,
): Pair<Int, Int>? {
    if (sourceWidthPx <= 0 || sourceHeightPx <= 0 || maxDimensionPx <= 0) return null
    val totalPixels = sourceWidthPx.toLong() * sourceHeightPx.toLong()
    if (totalPixels <= 0L || totalPixels > SCOPED_MEDIA_THUMBNAIL_MAX_PIXELS) return null
    val longest = max(sourceWidthPx, sourceHeightPx)
    if (longest <= maxDimensionPx) return sourceWidthPx to sourceHeightPx
    val scale = maxDimensionPx.toDouble() / longest.toDouble()
    val targetWidth = (sourceWidthPx * scale).roundToInt().coerceIn(1, maxDimensionPx)
    val targetHeight = (sourceHeightPx * scale).roundToInt().coerceIn(1, maxDimensionPx)
    return targetWidth to targetHeight
}

/**
 * Decodes verified session-scoped image bytes into a bounded [ImageBitmap] thumbnail
 * (at most [maxDimensionPx] on its longest edge). Returns `null` for non-image MIME types,
 * corrupt/truncated image data, or images exceeding [SCOPED_MEDIA_THUMBNAIL_MAX_PIXELS].
 */
internal expect fun decodeBoundedScopedMediaThumbnail(
    bytes: ByteArray,
    contentType: String,
    maxDimensionPx: Int = SCOPED_MEDIA_THUMBNAIL_MAX_DIMENSION_PX,
): DecodedScopedMediaThumbnail?
