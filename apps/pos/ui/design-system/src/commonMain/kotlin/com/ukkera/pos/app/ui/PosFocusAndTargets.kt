package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.sizeIn
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.dp


public fun Modifier.touchTarget(): Modifier = sizeIn(minWidth = 48.dp, minHeight = 48.dp).visibleKeyboardFocus()

/** Two-tone focus ring remains visible on both the white workspace and dark navigation rail. */
public fun Modifier.visibleKeyboardFocus(): Modifier = this then VisibleKeyboardFocusElement

private data object VisibleKeyboardFocusElement : ModifierNodeElement<VisibleKeyboardFocusNode>() {
    override fun create(): VisibleKeyboardFocusNode = VisibleKeyboardFocusNode()
    override fun update(node: VisibleKeyboardFocusNode) = Unit
    override fun InspectorInfo.inspectableProperties() {
        name = "visibleKeyboardFocus"
    }
}

private class VisibleKeyboardFocusNode :
    Modifier.Node(),
    FocusEventModifierNode,
    DrawModifierNode,
    CompositionLocalConsumerModifierNode {
    private var focused: Boolean = false

    override fun onFocusEvent(focusState: FocusState) {
        val next = focusState.isFocused
        if (focused != next) {
            focused = next
            invalidateDraw()
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (focused && size.minDimension > 0f) {
            val tokens = currentValueOf(LocalUkkeraTokens)
            // Two-tone WCAG 2.2 AA focus ring adapting dynamically to light and dark themes.
            val innerInset = 3.dp.toPx()
            val innerBounds = Size(
                (size.width - innerInset * 2).coerceAtLeast(0f),
                (size.height - innerInset * 2).coerceAtLeast(0f),
            )
            drawRoundRect(
                tokens.surface.card,
                Offset(innerInset, innerInset),
                innerBounds,
                CornerRadius(9.dp.toPx()),
                style = Stroke(1.5.dp.toPx()),
            )
            val outerInset = 1.dp.toPx()
            val outerBounds = Size(
                (size.width - outerInset * 2).coerceAtLeast(0f),
                (size.height - outerInset * 2).coerceAtLeast(0f),
            )
            drawRoundRect(
                tokens.border.focus,
                Offset(outerInset, outerInset),
                outerBounds,
                CornerRadius(11.dp.toPx()),
                style = Stroke(2.dp.toPx()),
            )
        }
    }
}
