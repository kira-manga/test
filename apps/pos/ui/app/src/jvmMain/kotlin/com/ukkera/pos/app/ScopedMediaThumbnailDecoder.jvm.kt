package com.ukkera.pos.app

import androidx.compose.ui.graphics.toComposeImageBitmap
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import javax.imageio.stream.MemoryCacheImageInputStream

internal actual fun decodeBoundedScopedMediaThumbnail(
    bytes: ByteArray,
    contentType: String,
    maxDimensionPx: Int,
): DecodedScopedMediaThumbnail? {
    if (bytes.isEmpty() || !contentType.startsWith("image/", ignoreCase = true)) return null
    return runCatching {
        MemoryCacheImageInputStream(ByteArrayInputStream(bytes)).use { input ->
            val readers = ImageIO.getImageReaders(input)
            if (!readers.hasNext()) return null
            val reader = readers.next()
            try {
                reader.setInput(input, true, true)
                val sourceWidth = reader.getWidth(0)
                val sourceHeight = reader.getHeight(0)
                val (targetWidth, targetHeight) = boundedThumbnailDimensions(
                    sourceWidthPx = sourceWidth,
                    sourceHeightPx = sourceHeight,
                    maxDimensionPx = maxDimensionPx,
                ) ?: return null
                val subsampleX = (sourceWidth / targetWidth).coerceAtLeast(1)
                val subsampleY = (sourceHeight / targetHeight).coerceAtLeast(1)
                val subsample = minOf(subsampleX, subsampleY).coerceAtLeast(1)
                val readParam = reader.defaultReadParam
                if (subsample > 1) {
                    readParam.setSourceSubsampling(subsample, subsample, 0, 0)
                }
                val decoded = reader.read(0, readParam) ?: return null
                if (subsample == 1) {
                    if (decoded.width != sourceWidth || decoded.height != sourceHeight) return null
                } else {
                    val expectedMinW = ((sourceWidth + subsample - 1) / subsample - 1).coerceAtLeast(1)
                    val expectedMinH = ((sourceHeight + subsample - 1) / subsample - 1).coerceAtLeast(1)
                    if (decoded.width !in expectedMinW..sourceWidth || decoded.height !in expectedMinH..sourceHeight) {
                        return null
                    }
                }
                val bounded = if (decoded.width == targetWidth && decoded.height == targetHeight) {
                    decoded
                } else {
                    BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_ARGB).also { scaled ->
                        val g = scaled.createGraphics()
                        try {
                            g.setRenderingHint(
                                RenderingHints.KEY_INTERPOLATION,
                                RenderingHints.VALUE_INTERPOLATION_BILINEAR,
                            )
                            g.drawImage(decoded, 0, 0, targetWidth, targetHeight, null)
                        } finally {
                            g.dispose()
                        }
                    }
                }
                DecodedScopedMediaThumbnail(
                    bitmap = bounded.toComposeImageBitmap(),
                    sourceWidthPx = sourceWidth,
                    sourceHeightPx = sourceHeight,
                    thumbnailWidthPx = targetWidth,
                    thumbnailHeightPx = targetHeight,
                )
            } finally {
                reader.dispose()
            }
        }
    }.getOrNull()
}
