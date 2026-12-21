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
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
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

private class VisibleKeyboardFocusNode : Modifier.Node(), FocusEventModifierNode, DrawModifierNode {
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
        if (focused) {
            // Two-tone WCAG 2.2 AA focus ring: inner white separation halo (>= 5.42:1 vs dark CTAs)
            // plus outer deep Ukkera brand-teal stroke (>= 5.27:1 vs white, page, and #D0E6E6 nav fill).
            val innerInset = 3.dp.toPx()
            val innerBounds = Size(
                (size.width - innerInset * 2).coerceAtLeast(0f),
                (size.height - innerInset * 2).coerceAtLeast(0f),
            )
            drawRoundRect(
                UkkeraLightTokens.surface.card,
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
                UkkeraLightTokens.border.focus,
                Offset(outerInset, outerInset),
                outerBounds,
                CornerRadius(11.dp.toPx()),
                style = Stroke(2.dp.toPx()),
            )
        }
    }
}
