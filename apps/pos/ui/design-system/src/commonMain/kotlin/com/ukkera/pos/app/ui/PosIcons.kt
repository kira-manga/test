package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp


public enum class Glyph {
    BAG, ORDER, WALLET, BOX, CHART, SETTINGS, PERSON, SEARCH, PLUS, MINUS,
    BACK, EXIT, INFO, CHECK, MENU, LOCK, REFRESH,
    CHEVRON_DOWN, CHEVRON_RIGHT, WARNING, PRINTER, TRUCK, GRID, SHIELD, DEVICES,
    CALENDAR, CLOCK, CLOSE, FILTER, TRASH, EDIT, PENDING, EYE, EYE_OFF,
    ARROW_DROP_DOWN, COPY, UPLOAD, DOWNLOAD, CHECK_CIRCLE,
    HELP, PLAY, COMPASS, BOOK_OPEN, ARROW_FORWARD, ARROW_BACK,
}

/** Small code-native icon set; no font glyph tricks, bitmap downloads or image-cache identity. */
private val vectors: Map<Glyph, ImageVector> = Glyph.entries.associateWith { glyph ->
    ImageVector.Builder(
        glyph.name,
        24.dp,
        24.dp,
        24f,
        24f,
        autoMirror = glyph in setOf(Glyph.BACK, Glyph.EXIT, Glyph.CHEVRON_RIGHT, Glyph.ARROW_FORWARD, Glyph.ARROW_BACK),
    ).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            when (glyph) {
                Glyph.BAG -> { moveTo(4f, 7f); lineTo(20f, 7f); lineTo(19f, 21f); lineTo(5f, 21f); close(); moveTo(8f, 8f); lineTo(8f, 6f); curveTo(8f, 1f, 16f, 1f, 16f, 6f); lineTo(16f, 8f) }
                Glyph.ORDER -> { moveTo(6f, 3f); lineTo(18f, 3f); lineTo(18f, 21f); lineTo(6f, 21f); close(); moveTo(9f, 8f); lineTo(15f, 8f); moveTo(9f, 12f); lineTo(15f, 12f); moveTo(9f, 16f); lineTo(13f, 16f) }
                Glyph.WALLET -> { moveTo(20f, 7f); lineTo(4f, 7f); lineTo(4f, 20f); lineTo(20f, 20f); close(); moveTo(4f, 7f); lineTo(4f, 4f); lineTo(17f, 4f); lineTo(17f, 7f); moveTo(20f, 11f); lineTo(15f, 11f); lineTo(15f, 16f); lineTo(20f, 16f); moveTo(17f, 13.5f); lineTo(17.1f, 13.5f) }
                Glyph.BOX -> { moveTo(3f, 7f); lineTo(12f, 3f); lineTo(21f, 7f); lineTo(21f, 17f); lineTo(12f, 22f); lineTo(3f, 17f); close(); moveTo(3f, 7f); lineTo(12f, 12f); lineTo(21f, 7f); moveTo(12f, 12f); lineTo(12f, 22f); moveTo(8f, 5f); lineTo(17f, 10f) }
                Glyph.CHART -> { moveTo(4f, 3f); lineTo(4f, 20f); lineTo(21f, 20f); moveTo(8f, 16f); lineTo(8f, 12f); moveTo(13f, 16f); lineTo(13f, 6f); moveTo(18f, 16f); lineTo(18f, 9f) }
                Glyph.SETTINGS -> { moveTo(5f, 3f); lineTo(5f, 8f); moveTo(5f, 12f); lineTo(5f, 21f); moveTo(12f, 3f); lineTo(12f, 13f); moveTo(12f, 17f); lineTo(12f, 21f); moveTo(19f, 3f); lineTo(19f, 6f); moveTo(19f, 10f); lineTo(19f, 21f); moveTo(2f, 10f); lineTo(8f, 10f); moveTo(9f, 15f); lineTo(15f, 15f); moveTo(16f, 8f); lineTo(22f, 8f) }
                Glyph.PERSON -> { circle(12f, 7f, 4f); moveTo(4f, 21f); curveTo(4f, 11f, 20f, 11f, 20f, 21f) }
                Glyph.SEARCH -> { circle(10f, 10f, 6f); moveTo(14.5f, 14.5f); lineTo(21f, 21f) }
                Glyph.PLUS -> { moveTo(12f, 5f); lineTo(12f, 19f); moveTo(5f, 12f); lineTo(19f, 12f) }
                Glyph.MINUS -> { moveTo(5f, 12f); lineTo(19f, 12f) }
                Glyph.BACK -> { moveTo(14f, 5f); lineTo(7f, 12f); lineTo(14f, 19f); moveTo(7f, 12f); lineTo(21f, 12f) }
                Glyph.EXIT -> { moveTo(10f, 4f); lineTo(4f, 4f); lineTo(4f, 20f); lineTo(10f, 20f); moveTo(10f, 12f); lineTo(22f, 12f); moveTo(17f, 7f); lineTo(22f, 12f); lineTo(17f, 17f) }
                Glyph.INFO -> { circle(12f, 12f, 9f); moveTo(12f, 11f); lineTo(12f, 17f); moveTo(12f, 7f); lineTo(12f, 7.1f) }
                Glyph.CHECK -> { moveTo(4f, 12f); lineTo(9f, 17f); lineTo(20f, 6f) }
                Glyph.MENU -> { moveTo(4f, 6f); lineTo(20f, 6f); moveTo(4f, 12f); lineTo(20f, 12f); moveTo(4f, 18f); lineTo(20f, 18f) }
                Glyph.LOCK -> { moveTo(6f, 10f); lineTo(18f, 10f); lineTo(18f, 21f); lineTo(6f, 21f); close(); moveTo(8f, 10f); lineTo(8f, 6f); curveTo(8f, 1f, 16f, 1f, 16f, 6f); lineTo(16f, 10f); moveTo(12f, 14f); lineTo(12f, 17f) }
                Glyph.REFRESH -> { moveTo(20f, 9f); curveTo(18f, 2f, 7f, 1f, 4f, 9f); moveTo(20f, 4f); lineTo(20f, 9f); lineTo(15f, 9f); moveTo(4f, 15f); curveTo(6f, 22f, 17f, 23f, 20f, 15f); moveTo(4f, 20f); lineTo(4f, 15f); lineTo(9f, 15f) }
                Glyph.CHEVRON_DOWN -> { moveTo(6f, 9f); lineTo(12f, 15f); lineTo(18f, 9f) }
                Glyph.CHEVRON_RIGHT -> { moveTo(9f, 6f); lineTo(15f, 12f); lineTo(9f, 18f) }
                Glyph.WARNING -> { moveTo(12f, 3f); lineTo(22f, 20f); lineTo(2f, 20f); close(); moveTo(12f, 9f); lineTo(12f, 14f); moveTo(12f, 17f); lineTo(12f, 17.2f) }
                Glyph.PRINTER -> { moveTo(6f, 9f); lineTo(6f, 3f); lineTo(18f, 3f); lineTo(18f, 9f); moveTo(6f, 18f); lineTo(3f, 18f); lineTo(3f, 10f); lineTo(21f, 10f); lineTo(21f, 18f); lineTo(18f, 18f); moveTo(6f, 14f); lineTo(18f, 14f); lineTo(18f, 21f); lineTo(6f, 21f); close() }
                Glyph.TRUCK -> { moveTo(2f, 6f); lineTo(15f, 6f); lineTo(15f, 16f); lineTo(2f, 16f); close(); moveTo(15f, 9f); lineTo(20f, 9f); lineTo(22f, 12f); lineTo(22f, 16f); lineTo(15f, 16f); circle(6.5f, 18f, 2f); circle(18.5f, 18f, 2f) }
                Glyph.GRID -> { moveTo(4f, 4f); lineTo(10f, 4f); lineTo(10f, 10f); lineTo(4f, 10f); close(); moveTo(14f, 4f); lineTo(20f, 4f); lineTo(20f, 10f); lineTo(14f, 10f); close(); moveTo(4f, 14f); lineTo(10f, 14f); lineTo(10f, 20f); lineTo(4f, 20f); close(); moveTo(14f, 14f); lineTo(20f, 14f); lineTo(20f, 20f); lineTo(14f, 20f); close() }
                Glyph.SHIELD -> { moveTo(12f, 3f); lineTo(20f, 6f); lineTo(20f, 12f); curveTo(20f, 17f, 16f, 20f, 12f, 21f); curveTo(8f, 20f, 4f, 17f, 4f, 12f); lineTo(4f, 6f); close() }
                Glyph.DEVICES -> { moveTo(3f, 5f); lineTo(16f, 5f); lineTo(16f, 15f); lineTo(3f, 15f); close(); moveTo(6f, 18f); lineTo(13f, 18f); moveTo(15f, 9f); lineTo(21f, 9f); lineTo(21f, 20f); lineTo(15f, 20f); close(); moveTo(17.5f, 17.5f); lineTo(18.5f, 17.5f) }
                Glyph.CALENDAR -> { moveTo(3f, 6f); lineTo(21f, 6f); lineTo(21f, 20f); lineTo(3f, 20f); close(); moveTo(3f, 10f); lineTo(21f, 10f); moveTo(8f, 3f); lineTo(8f, 7f); moveTo(16f, 3f); lineTo(16f, 7f); moveTo(8f, 14f); lineTo(8.1f, 14f); moveTo(12f, 14f); lineTo(12.1f, 14f); moveTo(16f, 14f); lineTo(16.1f, 14f); moveTo(8f, 17.5f); lineTo(8.1f, 17.5f); moveTo(12f, 17.5f); lineTo(12.1f, 17.5f) }
                Glyph.CLOCK -> { circle(12f, 12f, 9f); moveTo(12f, 7f); lineTo(12f, 12f); lineTo(15.5f, 14f) }
                Glyph.CLOSE -> { moveTo(6f, 6f); lineTo(18f, 18f); moveTo(18f, 6f); lineTo(6f, 18f) }
                Glyph.FILTER -> { moveTo(3f, 5f); lineTo(21f, 5f); lineTo(14f, 13f); lineTo(14f, 19f); lineTo(10f, 21f); lineTo(10f, 13f); close() }
                Glyph.TRASH -> { moveTo(3f, 6f); lineTo(21f, 6f); moveTo(8f, 6f); lineTo(8f, 4f); lineTo(16f, 4f); lineTo(16f, 6f); moveTo(5f, 6f); lineTo(6.5f, 20f); lineTo(17.5f, 20f); lineTo(19f, 6f); moveTo(10f, 10f); lineTo(10f, 16f); moveTo(14f, 10f); lineTo(14f, 16f) }
                Glyph.EDIT -> { moveTo(4f, 20f); lineTo(8.5f, 19f); lineTo(19.5f, 8f); lineTo(16f, 4.5f); lineTo(5f, 15.5f); close(); moveTo(13.5f, 7f); lineTo(17f, 10.5f) }
                Glyph.PENDING -> { moveTo(6f, 3f); lineTo(18f, 3f); moveTo(6f, 21f); lineTo(18f, 21f); moveTo(7f, 3f); lineTo(7f, 7f); lineTo(12f, 12f); lineTo(7f, 17f); lineTo(7f, 21f); moveTo(17f, 3f); lineTo(17f, 7f); lineTo(12f, 12f); lineTo(17f, 17f); lineTo(17f, 21f) }
                Glyph.EYE -> { moveTo(2f, 12f); curveTo(5f, 6f, 19f, 6f, 22f, 12f); curveTo(19f, 18f, 5f, 18f, 2f, 12f); close(); circle(12f, 12f, 3f) }
                Glyph.EYE_OFF -> { moveTo(2f, 12f); curveTo(5f, 6f, 19f, 6f, 22f, 12f); curveTo(19f, 18f, 5f, 18f, 2f, 12f); close(); circle(12f, 12f, 3f); moveTo(4f, 4f); lineTo(20f, 20f) }
                Glyph.ARROW_DROP_DOWN -> { moveTo(7f, 10f); lineTo(12f, 15f); lineTo(17f, 10f); close() }
                Glyph.COPY -> { moveTo(9f, 9f); lineTo(20f, 9f); lineTo(20f, 20f); lineTo(9f, 20f); close(); moveTo(15f, 9f); lineTo(15f, 4f); lineTo(4f, 4f); lineTo(4f, 15f); lineTo(9f, 15f) }
                Glyph.UPLOAD -> { moveTo(12f, 15f); lineTo(12f, 4f); moveTo(7.5f, 8.5f); lineTo(12f, 4f); lineTo(16.5f, 8.5f); moveTo(4f, 16f); lineTo(4f, 20f); lineTo(20f, 20f); lineTo(20f, 16f) }
                Glyph.DOWNLOAD -> { moveTo(12f, 4f); lineTo(12f, 15f); moveTo(7.5f, 10.5f); lineTo(12f, 15f); lineTo(16.5f, 10.5f); moveTo(4f, 16f); lineTo(4f, 20f); lineTo(20f, 20f); lineTo(20f, 16f) }
                Glyph.CHECK_CIRCLE -> { circle(12f, 12f, 9f); moveTo(8f, 12.5f); lineTo(10.8f, 15.2f); lineTo(16.5f, 9.5f) }
                Glyph.HELP -> { circle(12f, 12f, 9f); moveTo(9.3f, 9.4f); curveTo(9.3f, 7.6f, 10.6f, 6.6f, 12.1f, 6.6f); curveTo(13.8f, 6.6f, 14.9f, 7.6f, 14.9f, 9.1f); curveTo(14.9f, 10.6f, 13.4f, 11.2f, 12.5f, 11.9f); curveTo(12.1f, 12.2f, 12f, 12.7f, 12f, 13.4f); moveTo(12f, 16.6f); lineTo(12f, 16.7f) }
                Glyph.PLAY -> { moveTo(8f, 5.5f); lineTo(19f, 12f); lineTo(8f, 18.5f); close() }
                Glyph.COMPASS -> { circle(12f, 12f, 9f); moveTo(15.8f, 8.2f); lineTo(13.8f, 13.8f); lineTo(8.2f, 15.8f); lineTo(10.2f, 10.2f); close() }
                Glyph.BOOK_OPEN -> { moveTo(12f, 6.5f); curveTo(10.2f, 5.1f, 7.2f, 4.8f, 3.5f, 5.5f); lineTo(3.5f, 18.5f); curveTo(7.2f, 17.8f, 10.2f, 18.2f, 12f, 19.5f); moveTo(12f, 6.5f); curveTo(13.8f, 5.1f, 16.8f, 4.8f, 20.5f, 5.5f); lineTo(20.5f, 18.5f); curveTo(16.8f, 17.8f, 13.8f, 18.2f, 12f, 19.5f); moveTo(12f, 6.5f); lineTo(12f, 19.5f) }
                Glyph.ARROW_FORWARD -> { moveTo(10f, 5f); lineTo(17f, 12f); lineTo(10f, 19f); moveTo(17f, 12f); lineTo(3f, 12f) }
                Glyph.ARROW_BACK -> { moveTo(14f, 5f); lineTo(7f, 12f); lineTo(14f, 19f); moveTo(7f, 12f); lineTo(21f, 12f) }
            }
        }
    }.build()
}

private fun PathBuilder.circle(x: Float, y: Float, radius: Float) {
    moveTo(x + radius, y)
    arcTo(radius, radius, 0f, true, true, x - radius, y)
    arcTo(radius, radius, 0f, true, true, x + radius, y)
    close()
}

@Composable
public fun PosIcon(
    glyph: Glyph,
    description: String? = null,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    size: Dp = 22.dp,
) {
    Icon(vectors.getValue(glyph), description, modifier.size(size), tint = tint)
}
