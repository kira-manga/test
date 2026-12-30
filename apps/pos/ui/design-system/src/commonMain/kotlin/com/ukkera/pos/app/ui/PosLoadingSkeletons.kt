package com.ukkera.pos.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
private fun rememberSkeletonPulseAlpha(): State<Float> {
    val transition = rememberInfiniteTransition(label = "pos-skeleton")
    return transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.90f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pos-skeleton-alpha",
    )
}

/**
 * Calm pulsing skeleton placeholder on warm stone tones used while initial workspace/catalog/report pages load.
 */
@Composable
public fun PosSkeletonBlock(
    modifier: Modifier = Modifier,
    height: Dp = 16.dp,
    shape: Shape = RoundedCornerShape(8.dp),
) {
    val alphaState = rememberSkeletonPulseAlpha()
    PosSkeletonBlockInternal(
        alphaState = alphaState,
        modifier = modifier,
        height = height,
        shape = shape,
    )
}

@Composable
private fun PosSkeletonBlockInternal(
    alphaState: State<Float>,
    modifier: Modifier = Modifier,
    height: Dp = 16.dp,
    shape: Shape = RoundedCornerShape(8.dp),
) {
    val tokens = LocalUkkeraTokens.current
    // Defer the animated alpha read to the draw phase via graphicsLayer so 60fps pulsing
    // invalidates only drawing and never triggers composition-phase recompositions.
    Box(
        modifier = modifier
            .height(height)
            .graphicsLayer { alpha = alphaState.value }
            .clip(shape)
            .background(tokens.surface.sunken),
    )
}

/**
 * Multi-row card skeleton matching the vertical density of Orders, Stock, People, Drawer, and Reports.
 */
@Composable
public fun PosSkeletonCardList(
    rows: Int = 4,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUkkeraTokens.current
    val pulseAlpha = rememberSkeletonPulseAlpha()
    Column(
        modifier = modifier.fillMaxWidth().testTag("pos_skeleton_card_list"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        repeat(rows.coerceIn(1, 8)) { idx ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(tokens.radius.xxl),
                color = tokens.surface.card,
                border = BorderStroke(1.dp, tokens.border.default),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PosSkeletonBlockInternal(
                            alphaState = pulseAlpha,
                            modifier = Modifier.fillMaxWidth(if (idx % 2 == 0) 0.56f else 0.44f),
                            height = 16.dp,
                        )
                        PosSkeletonBlockInternal(
                            alphaState = pulseAlpha,
                            modifier = Modifier.fillMaxWidth(if (idx % 2 == 0) 0.38f else 0.62f),
                            height = 12.dp,
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                    PosSkeletonBlockInternal(
                        alphaState = pulseAlpha,
                        modifier = Modifier.width(68.dp),
                        height = 24.dp,
                        shape = RoundedCornerShape(999.dp),
                    )
                }
            }
        }
    }
}

/**
 * Multi-column product tile skeleton matching the Cashier Register product grid density.
 */
@Composable
public fun PosSkeletonGrid(
    columns: Int = 3,
    rows: Int = 2,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUkkeraTokens.current
    val pulseAlpha = rememberSkeletonPulseAlpha()
    val safeCols = columns.coerceIn(1, 4)
    Column(
        modifier = modifier.fillMaxWidth().testTag("pos_skeleton_grid"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        repeat(rows.coerceIn(1, 4)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                repeat(safeCols) {
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(tokens.radius.xxl),
                        color = tokens.surface.card,
                        border = BorderStroke(1.dp, tokens.border.default),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            PosSkeletonBlockInternal(
                                alphaState = pulseAlpha,
                                modifier = Modifier.fillMaxWidth(0.75f),
                                height = 16.dp,
                            )
                            PosSkeletonBlockInternal(
                                alphaState = pulseAlpha,
                                modifier = Modifier.fillMaxWidth(0.45f),
                                height = 12.dp,
                            )
                            Spacer(Modifier.height(4.dp))
                            PosSkeletonBlockInternal(
                                alphaState = pulseAlpha,
                                modifier = Modifier.width(72.dp),
                                height = 22.dp,
                                shape = RoundedCornerShape(8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Smooth cross-fade container between loading skeletons and loaded screen content.
 */
@Composable
public fun <T> PosContentTransition(
    targetState: T,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    AnimatedContent(
        targetState = targetState,
        modifier = modifier,
        transitionSpec = {
            fadeIn(animationSpec = tween(durationMillis = 180)) togetherWith
                fadeOut(animationSpec = tween(durationMillis = 140))
        },
        label = "pos-content-transition",
    ) { value ->
        content(value)
    }
}

@Composable
public fun PosFixedProgressSlot(
    visible: Boolean,
    modifier: Modifier = Modifier,
    color: Color = LocalUkkeraTokens.current.brand.action,
) {
    Box(modifier.fillMaxWidth().height(3.dp)) {
        if (visible) LinearProgressIndicator(modifier = Modifier.fillMaxSize(), color = color)
    }
}
