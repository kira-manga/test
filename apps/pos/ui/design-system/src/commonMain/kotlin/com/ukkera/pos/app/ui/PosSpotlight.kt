package com.ukkera.pos.app.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

public enum class SpotlightPlacement {
    AUTO,
    TOP,
    BOTTOM,
    START,
    END,
    CENTER,
}

public enum class SpotlightShape {
    ROUNDED_RECT,
    CIRCLE,
}

@Immutable
public data class SpotlightAnchorBounds(
    val boundsInHost: Rect,
    val cornerRadius: Dp,
    val padding: Dp,
    val shape: SpotlightShape,
)

@Stable
public class SpotlightAnchorRegistry {
    private data class AnchorEntry(
        val coords: LayoutCoordinates,
        val cornerRadius: Dp,
        val padding: Dp,
        val shape: SpotlightShape,
        val owner: Any?,
    )

    private val entries: MutableMap<String, AnchorEntry> = mutableMapOf()

    public val anchors: SnapshotStateMap<String, SpotlightAnchorBounds> = mutableStateMapOf()

    public var hostCoordinates: LayoutCoordinates? = null
        set(value) {
            field = value
            if (value != null && value.isAttached) {
                refreshAll()
            }
        }

    public fun register(
        id: String,
        coords: LayoutCoordinates,
        cornerRadius: Dp = 12.dp,
        padding: Dp = 6.dp,
        shape: SpotlightShape = SpotlightShape.ROUNDED_RECT,
    ) {
        registerInternal(id, coords, cornerRadius, padding, shape, owner = null)
    }

    internal fun registerInternal(
        id: String,
        coords: LayoutCoordinates,
        cornerRadius: Dp,
        padding: Dp,
        shape: SpotlightShape,
        owner: Any?,
    ) {
        if (!coords.isAttached) return
        val entry = AnchorEntry(coords, cornerRadius, padding, shape, owner)
        entries[id] = entry
        updateBounds(id, entry)
    }

    public fun unregister(id: String) {
        entries.remove(id)
        anchors.remove(id)
    }

    internal fun unregisterInternal(id: String, owner: Any?) {
        val current = entries[id] ?: return
        if (owner == null || current.owner === owner) {
            entries.remove(id)
            anchors.remove(id)
        }
    }

    public fun boundsFor(id: String): SpotlightAnchorBounds? = anchors[id]

    private fun refreshAll() {
        val iterator = entries.entries.iterator()
        while (iterator.hasNext()) {
            val (id, entry) = iterator.next()
            if (!entry.coords.isAttached) {
                iterator.remove()
                anchors.remove(id)
            } else {
                updateBounds(id, entry)
            }
        }
    }

    private fun updateBounds(id: String, entry: AnchorEntry) {
        val host = hostCoordinates ?: return
        if (!host.isAttached || !entry.coords.isAttached) return
        val rect = try {
            host.localBoundingBoxOf(entry.coords, clipBounds = false)
        } catch (_: IllegalArgumentException) {
            return
        }
        if (rect.width <= BOUNDS_DEBOUNCE_PX || rect.height <= BOUNDS_DEBOUNCE_PX) {
            anchors.remove(id)
            return
        }
        val existing = anchors[id]
        if (
            existing != null &&
            existing.boundsInHost.withinThreshold(rect, BOUNDS_DEBOUNCE_PX) &&
            existing.cornerRadius == entry.cornerRadius &&
            existing.padding == entry.padding &&
            existing.shape == entry.shape
        ) {
            return
        }
        anchors[id] = SpotlightAnchorBounds(
            boundsInHost = rect,
            cornerRadius = entry.cornerRadius,
            padding = entry.padding,
            shape = entry.shape,
        )
    }

    private companion object {
        private const val BOUNDS_DEBOUNCE_PX: Float = 0.5f

        private fun Rect.withinThreshold(other: Rect, thresholdPx: Float): Boolean =
            abs(left - other.left) <= thresholdPx &&
                abs(top - other.top) <= thresholdPx &&
                abs(right - other.right) <= thresholdPx &&
                abs(bottom - other.bottom) <= thresholdPx
    }
}

public val LocalSpotlightRegistry: ProvidableCompositionLocal<SpotlightAnchorRegistry> =
    staticCompositionLocalOf { SpotlightAnchorRegistry() }

/**
 * Optional callback provided by the app shell so interactive buttons tagged with a training
 * spotlight anchor can notify the active guided tour and auto-advance sandbox steps.
 */
public val LocalOnTrainingAnchorInteracted: ProvidableCompositionLocal<((String) -> Unit)?> =
    staticCompositionLocalOf { null }

public fun Modifier.spotlightAnchor(
    id: String,
    cornerRadius: Dp = 12.dp,
    padding: Dp = 6.dp,
    shape: SpotlightShape = SpotlightShape.ROUNDED_RECT,
): Modifier = this then SpotlightAnchorElement(
    id = id,
    cornerRadius = cornerRadius,
    padding = padding,
    shape = shape,
)

private data class SpotlightAnchorElement(
    val id: String,
    val cornerRadius: Dp,
    val padding: Dp,
    val shape: SpotlightShape,
) : ModifierNodeElement<SpotlightAnchorNode>() {
    override fun create(): SpotlightAnchorNode = SpotlightAnchorNode(id, cornerRadius, padding, shape)

    override fun update(node: SpotlightAnchorNode) {
        node.updateSpec(id, cornerRadius, padding, shape)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "spotlightAnchor"
        properties["id"] = id
        properties["cornerRadius"] = cornerRadius
        properties["padding"] = padding
        properties["shape"] = shape
    }
}

private class SpotlightAnchorNode(
    private var id: String,
    private var cornerRadius: Dp,
    private var padding: Dp,
    private var shape: SpotlightShape,
) : Modifier.Node(),
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode {

    private var lastRegistry: SpotlightAnchorRegistry? = null
    private var lastCoordinates: LayoutCoordinates? = null

    fun updateSpec(
        newId: String,
        newCornerRadius: Dp,
        newPadding: Dp,
        newShape: SpotlightShape,
    ) {
        val oldId = id
        val specChanged = oldId != newId ||
            cornerRadius != newCornerRadius ||
            padding != newPadding ||
            shape != newShape
        if (!specChanged) return

        if (oldId != newId) {
            lastRegistry?.unregisterInternal(oldId, owner = this)
        }
        id = newId
        cornerRadius = newCornerRadius
        padding = newPadding
        shape = newShape

        val coords = lastCoordinates
        if (isAttached && coords != null && coords.isAttached) {
            val registry = currentValueOf(LocalSpotlightRegistry)
            if (lastRegistry != null && lastRegistry !== registry) {
                lastRegistry?.unregisterInternal(oldId, owner = this)
            }
            lastRegistry = registry
            registry.registerInternal(id, coords, cornerRadius, padding, shape, owner = this)
        }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        lastCoordinates = coordinates
        val registry = currentValueOf(LocalSpotlightRegistry)
        if (lastRegistry != null && lastRegistry !== registry) {
            lastRegistry?.unregisterInternal(id, owner = this)
        }
        lastRegistry = registry
        registry.registerInternal(id, coordinates, cornerRadius, padding, shape, owner = this)
    }

    override fun onDetach() {
        lastRegistry?.unregisterInternal(id, owner = this)
        lastRegistry = null
        lastCoordinates = null
    }
}

@Immutable
public data class CoachCardPlacement(
    val offset: IntOffset,
    val maxWidthPx: Int,
    val resolvedSide: SpotlightPlacement,
)

/**
 * Pure, RTL-aware coach-mark placement solver.
 *
 * Evaluates candidate sides in priority order (`BOTTOM -> TOP -> END -> START`, or [preferred] first
 * when explicitly specified), mirroring `START`/`END` cleanly for [isRtl], clamping strictly within
 * [marginPx] and above [bottomSafeInsetPx], and falling back to [SpotlightPlacement.CENTER] when
 * [targetRect] is null or no side fits without overlapping the target or safe insets.
 */
public fun computeCoachCardPlacement(
    targetRect: Rect?,
    viewportSize: IntSize,
    cardSize: IntSize,
    preferred: SpotlightPlacement,
    isRtl: Boolean,
    marginPx: Int,
    gapPx: Int,
    bottomSafeInsetPx: Int,
): CoachCardPlacement {
    val safeMargin = marginPx.coerceAtLeast(0)
    val safeGap = gapPx.coerceAtLeast(0)
    val safeBottomInset = bottomSafeInsetPx.coerceAtLeast(0)

    val usableLeft = safeMargin.coerceAtMost(viewportSize.width.coerceAtLeast(0))
    val usableRight = (viewportSize.width - safeMargin).coerceAtLeast(usableLeft)
    val usableTop = safeMargin.coerceAtMost(viewportSize.height.coerceAtLeast(0))
    val usableBottom = (viewportSize.height - safeMargin - safeBottomInset).coerceAtLeast(usableTop)

    val usableWidth = (usableRight - usableLeft).coerceAtLeast(0)
    val usableHeight = (usableBottom - usableTop).coerceAtLeast(0)

    val cardW = cardSize.width.coerceIn(0, usableWidth)
    val cardH = cardSize.height.coerceIn(0, usableHeight)

    fun clampX(x: Int): Int = x.coerceIn(usableLeft, (usableRight - cardW).coerceAtLeast(usableLeft))
    fun clampY(y: Int): Int = y.coerceIn(usableTop, (usableBottom - cardH).coerceAtLeast(usableTop))

    val centeredX = clampX(usableLeft + (usableWidth - cardW) / 2)
    val centeredY = clampY(usableTop + (usableHeight - cardH) / 2)

    if (
        targetRect == null ||
        preferred == SpotlightPlacement.CENTER ||
        targetRect.width <= 0f ||
        targetRect.height <= 0f ||
        usableWidth <= 0 ||
        usableHeight <= 0
    ) {
        return CoachCardPlacement(
            offset = IntOffset(centeredX, centeredY),
            maxWidthPx = usableWidth,
            resolvedSide = SpotlightPlacement.CENTER,
        )
    }

    val defaultOrder = listOf(
        SpotlightPlacement.BOTTOM,
        SpotlightPlacement.TOP,
        SpotlightPlacement.END,
        SpotlightPlacement.START,
    )
    val candidates = when (preferred) {
        SpotlightPlacement.AUTO -> defaultOrder
        else -> buildList(defaultOrder.size) {
            add(preferred)
            defaultOrder.forEach { side -> if (side != preferred) add(side) }
        }
    }

    val targetCenterX = targetRect.center.x
    val targetCenterY = targetRect.center.y

    for (side in candidates) {
        val candidateOffset: IntOffset? = when (side) {
            SpotlightPlacement.BOTTOM -> {
                val y = (targetRect.bottom + safeGap).roundToInt()
                if (y >= usableTop && y + cardH <= usableBottom) {
                    IntOffset(clampX((targetCenterX - cardW / 2f).roundToInt()), y)
                } else {
                    null
                }
            }
            SpotlightPlacement.TOP -> {
                val y = (targetRect.top - safeGap - cardH).roundToInt()
                if (y >= usableTop && y + cardH <= usableBottom) {
                    IntOffset(clampX((targetCenterX - cardW / 2f).roundToInt()), y)
                } else {
                    null
                }
            }
            SpotlightPlacement.END -> {
                val placePhysicallyRight = !isRtl
                if (placePhysicallyRight) {
                    val x = (targetRect.right + safeGap).roundToInt()
                    if (x >= usableLeft && x + cardW <= usableRight) {
                        IntOffset(x, clampY((targetCenterY - cardH / 2f).roundToInt()))
                    } else {
                        null
                    }
                } else {
                    val x = (targetRect.left - safeGap - cardW).roundToInt()
                    if (x >= usableLeft && x + cardW <= usableRight) {
                        IntOffset(x, clampY((targetCenterY - cardH / 2f).roundToInt()))
                    } else {
                        null
                    }
                }
            }
            SpotlightPlacement.START -> {
                val placePhysicallyLeft = !isRtl
                if (placePhysicallyLeft) {
                    val x = (targetRect.left - safeGap - cardW).roundToInt()
                    if (x >= usableLeft && x + cardW <= usableRight) {
                        IntOffset(x, clampY((targetCenterY - cardH / 2f).roundToInt()))
                    } else {
                        null
                    }
                } else {
                    val x = (targetRect.right + safeGap).roundToInt()
                    if (x >= usableLeft && x + cardW <= usableRight) {
                        IntOffset(x, clampY((targetCenterY - cardH / 2f).roundToInt()))
                    } else {
                        null
                    }
                }
            }
            SpotlightPlacement.AUTO, SpotlightPlacement.CENTER -> null
        }

        if (candidateOffset != null) {
            return CoachCardPlacement(
                offset = candidateOffset,
                maxWidthPx = usableWidth,
                resolvedSide = side,
            )
        }
    }

    return CoachCardPlacement(
        offset = IntOffset(centeredX, centeredY),
        maxWidthPx = usableWidth,
        resolvedSide = SpotlightPlacement.CENTER,
    )
}

@Immutable
public data class PosSpotlightStepUi(
    val stepNumber: Int,
    val totalSteps: Int,
    val moduleBadge: String,
    val title: String,
    val whatText: String,
    val actionText: String,
    val whyText: String,
    val anchorId: String?,
    val preferredPlacement: SpotlightPlacement = SpotlightPlacement.AUTO,
    val allowTargetTap: Boolean = false,
    val canGoBack: Boolean = false,
    val isLastStep: Boolean = false,
    val nextLabel: String,
    val backLabel: String,
    val skipLabel: String,
    val restartLabel: String,
    val stepCounterText: String,
    val whatLabel: String,
    val actionLabel: String,
    val whyLabel: String,
    val visualContent: (@Composable () -> Unit)? = null,
)

/**
 * Root container that provides [LocalSpotlightRegistry] to its subtree and renders
 * [PosSpotlightOverlay] above the workspace whenever [activeStep] is non-null.
 */
@Composable
public fun PosSpotlightHost(
    activeStep: PosSpotlightStepUi?,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onSkip: () -> Unit,
    onRestart: () -> Unit,
    modifier: Modifier = Modifier,
    registry: SpotlightAnchorRegistry = remember { SpotlightAnchorRegistry() },
    bottomSafeInset: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    var hostSize by remember { mutableStateOf(IntSize.Zero) }

    DisposableEffect(registry) {
        onDispose {
            registry.hostCoordinates = null
        }
    }

    CompositionLocalProvider(LocalSpotlightRegistry provides registry) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    registry.hostCoordinates = coords
                    if (coords.size != hostSize) {
                        hostSize = coords.size
                    }
                },
        ) {
            content()
            if (activeStep != null) {
                PosSpotlightOverlay(
                    step = activeStep,
                    registry = registry,
                    viewportSize = hostSize,
                    onNext = onNext,
                    onBack = onBack,
                    onSkip = onSkip,
                    onRestart = onRestart,
                    bottomSafeInset = bottomSafeInset,
                )
            }
        }
    }
}

/**
 * Cross-platform vector-cutout spotlight scrim + floating coach-mark card overlay.
 *
 * Uses `Path.combine(PathOperation.Difference)` (zero offscreen blend modes) for uniform rendering
 * on Desktop JVM (Skia), Android (API 24+ HWUI/Canvas), and iOS (Metal/Skia).
 */
@Composable
public fun PosSpotlightOverlay(
    step: PosSpotlightStepUi,
    registry: SpotlightAnchorRegistry,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onSkip: () -> Unit,
    onRestart: () -> Unit,
    modifier: Modifier = Modifier,
    viewportSize: IntSize = IntSize.Zero,
    bottomSafeInset: Dp = 0.dp,
) {
    val tokens = LocalUkkeraTokens.current
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val focusRequester = remember { FocusRequester() }

    var measuredViewport by remember { mutableStateOf(IntSize.Zero) }
    val effectiveViewport = if (viewportSize.width > 0 && viewportSize.height > 0) {
        viewportSize
    } else {
        measuredViewport
    }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    val anchorBounds = step.anchorId?.let { registry.boundsFor(it) }
    val resolvedCutout: ResolvedCutout? = if (
        anchorBounds != null &&
        effectiveViewport.width > 0 &&
        effectiveViewport.height > 0
    ) {
        val padPx = with(density) { anchorBounds.padding.toPx() }
        val maxW = effectiveViewport.width.toFloat()
        val maxH = effectiveViewport.height.toFloat()
        val expanded = Rect(
            left = (anchorBounds.boundsInHost.left - padPx).coerceIn(0f, maxW),
            top = (anchorBounds.boundsInHost.top - padPx).coerceIn(0f, maxH),
            right = (anchorBounds.boundsInHost.right + padPx).coerceIn(0f, maxW),
            bottom = (anchorBounds.boundsInHost.bottom + padPx).coerceIn(0f, maxH),
        )
        val cutoutRect = if (anchorBounds.shape == SpotlightShape.CIRCLE) {
            val radius = maxOf(expanded.width, expanded.height) / 2f
            val cx = expanded.center.x
            val cy = expanded.center.y
            Rect(
                left = (cx - radius).coerceIn(0f, maxW),
                top = (cy - radius).coerceIn(0f, maxH),
                right = (cx + radius).coerceIn(0f, maxW),
                bottom = (cy + radius).coerceIn(0f, maxH),
            )
        } else {
            expanded
        }
        if (cutoutRect.width > 1f && cutoutRect.height > 1f) {
            ResolvedCutout(
                rect = cutoutRect,
                cornerRadiusPx = with(density) { anchorBounds.cornerRadius.toPx() },
                shape = anchorBounds.shape,
            )
        } else {
            null
        }
    } else {
        null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("spotlight-overlay")
            .onSizeChanged { size ->
                if (size != measuredViewport) measuredViewport = size
            }
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (keyEvent.key) {
                    Key.Escape -> {
                        onSkip()
                        true
                    }
                    Key.DirectionRight -> {
                        if (isRtl) {
                            if (step.canGoBack) {
                                onBack()
                                true
                            } else {
                                false
                            }
                        } else {
                            onNext()
                            true
                        }
                    }
                    Key.DirectionLeft -> {
                        if (isRtl) {
                            onNext()
                            true
                        } else if (step.canGoBack) {
                            onBack()
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            },
    ) {
        // 1. Visual vector-cutout scrim (non-pointer Canvas)
        SpotlightScrimCanvas(
            cutout = resolvedCutout,
            ringColor = tokens.brand.primary,
            glowColor = tokens.brand.primary.copy(alpha = 0.32f),
            scrimColor = Color.Black.copy(alpha = 0.68f),
            durationMs = tokens.motion.baseMs,
        )

        // 2. Dual pointer blocker layer (sits behind the coach card, above underlying workspace)
        if (!step.allowTargetTap || resolvedCutout == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .blockAllPointers(),
            )
        } else if (effectiveViewport.width > 0 && effectiveViewport.height > 0) {
            SpotlightCutoutPointerBlockers(
                viewportSize = effectiveViewport,
                holeRect = resolvedCutout.rect,
            )
        }

        // 3. Floating coach-mark card placed cleanly via pure placement math
        val marginPx = with(density) { 16.dp.roundToPx() }
        val gapPx = with(density) { 14.dp.roundToPx() }
        val bottomSafeInsetPx = with(density) { bottomSafeInset.roundToPx() }
        val maxCardWidthLimitPx = with(density) { 380.dp.roundToPx() }
        val minNonOverlappingHeightPx = with(density) { 210.dp.roundToPx() }

        Layout(
            modifier = Modifier.fillMaxSize(),
            content = {
                PosCoachMarkCard(
                    step = step,
                    onNext = onNext,
                    onBack = onBack,
                    onSkip = onSkip,
                    onRestart = onRestart,
                )
            },
        ) { measurables, constraints ->
            val vpW = if (constraints.hasBoundedWidth) constraints.maxWidth else effectiveViewport.width
            val vpH = if (constraints.hasBoundedHeight) constraints.maxHeight else effectiveViewport.height
            val usableLeft = marginPx.coerceAtMost(vpW.coerceAtLeast(0))
            val usableRight = (vpW - marginPx).coerceAtLeast(usableLeft)
            val usableTop = marginPx.coerceAtMost(vpH.coerceAtLeast(0))
            val usableBottom = (vpH - marginPx - bottomSafeInsetPx).coerceAtLeast(usableTop)
            val usableW = (usableRight - usableLeft).coerceAtLeast(0)
            val usableH = (usableBottom - usableTop).coerceAtLeast(0)
            val cardMaxW = minOf(maxCardWidthLimitPx, usableW).coerceAtLeast(0)

            // When anchored to a cutout, prefer capping height to the largest non-overlapping
            // vertical side (BOTTOM / TOP) so the scrollable coach card never falls back to CENTER
            // and covers the spotlighted target on compact phones or taller Arabic typography.
            val cutoutRect = resolvedCutout?.rect
            val cardMaxH = if (cutoutRect != null && step.preferredPlacement != SpotlightPlacement.CENTER) {
                val spaceBelow = (usableBottom - (cutoutRect.bottom + gapPx)).roundToInt().coerceAtLeast(0)
                val spaceAbove = ((cutoutRect.top - gapPx) - usableTop).roundToInt().coerceAtLeast(0)
                val spaceRight = (usableRight - (cutoutRect.right + gapPx)).roundToInt().coerceAtLeast(0)
                val spaceLeft = ((cutoutRect.left - gapPx) - usableLeft).roundToInt().coerceAtLeast(0)
                val bestVerticalSpace = maxOf(spaceBelow, spaceAbove)
                val horizontalSideFits = (step.preferredPlacement == SpotlightPlacement.END ||
                    step.preferredPlacement == SpotlightPlacement.START) &&
                    maxOf(spaceRight, spaceLeft) >= cardMaxW
                if (!horizontalSideFits && bestVerticalSpace >= minNonOverlappingHeightPx) {
                    minOf(usableH, bestVerticalSpace)
                } else {
                    usableH
                }
            } else {
                usableH
            }

            val placeable = measurables.first().measure(
                Constraints(
                    minWidth = 0,
                    maxWidth = cardMaxW,
                    minHeight = 0,
                    maxHeight = cardMaxH,
                ),
            )
            val placement = computeCoachCardPlacement(
                targetRect = cutoutRect,
                viewportSize = IntSize(vpW, vpH),
                cardSize = IntSize(placeable.width, placeable.height),
                preferred = step.preferredPlacement,
                isRtl = isRtl,
                marginPx = marginPx,
                gapPx = gapPx,
                bottomSafeInsetPx = bottomSafeInsetPx,
            )
            layout(vpW, vpH) {
                // `place` uses physical top-left coordinates without RTL mirroring, matching
                // `computeCoachCardPlacement` and `Canvas` coordinates.
                placeable.place(placement.offset.x, placement.offset.y)
            }
        }
    }
}

private data class ResolvedCutout(
    val rect: Rect,
    val cornerRadiusPx: Float,
    val shape: SpotlightShape,
)

@Composable
private fun SpotlightScrimCanvas(
    cutout: ResolvedCutout?,
    ringColor: Color,
    glowColor: Color,
    scrimColor: Color,
    durationMs: Int,
) {
    if (cutout == null) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(color = scrimColor)
        }
        return
    }

    val animSpec = tween<Float>(durationMillis = durationMs, easing = FastOutSlowInEasing)
    val left by animateFloatAsState(targetValue = cutout.rect.left, animationSpec = animSpec, label = "spotlight-left")
    val top by animateFloatAsState(targetValue = cutout.rect.top, animationSpec = animSpec, label = "spotlight-top")
    val right by animateFloatAsState(targetValue = cutout.rect.right, animationSpec = animSpec, label = "spotlight-right")
    val bottom by animateFloatAsState(targetValue = cutout.rect.bottom, animationSpec = animSpec, label = "spotlight-bottom")
    val radius by animateFloatAsState(targetValue = cutout.cornerRadiusPx, animationSpec = animSpec, label = "spotlight-radius")
    val outerPath = remember { Path() }
    val holePath = remember { Path() }
    val scrimPath = remember { Path() }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val animatedRect = Rect(
            left = left.coerceIn(0f, size.width),
            top = top.coerceIn(0f, size.height),
            right = right.coerceIn(0f, size.width),
            bottom = bottom.coerceIn(0f, size.height),
        )
        if (animatedRect.width <= 1f || animatedRect.height <= 1f) {
            drawRect(color = scrimColor)
            return@Canvas
        }

        outerPath.reset()
        outerPath.addRect(Rect(0f, 0f, size.width, size.height))

        holePath.reset()
        when (cutout.shape) {
            SpotlightShape.ROUNDED_RECT -> {
                val clampedR = radius.coerceIn(0f, minOf(animatedRect.width, animatedRect.height) / 2f)
                holePath.addRoundRect(
                    RoundRect(
                        rect = animatedRect,
                        cornerRadius = CornerRadius(clampedR, clampedR),
                    ),
                )
            }
            SpotlightShape.CIRCLE -> {
                val circleR = maxOf(animatedRect.width, animatedRect.height) / 2f
                val center = animatedRect.center
                holePath.addOval(
                    Rect(
                        left = center.x - circleR,
                        top = center.y - circleR,
                        right = center.x + circleR,
                        bottom = center.y + circleR,
                    ),
                )
            }
        }

        scrimPath.reset()
        scrimPath.op(outerPath, holePath, PathOperation.Difference)
        drawPath(path = scrimPath, color = scrimColor)

        val glowStroke = Stroke(width = 6.dp.toPx())
        val ringStroke = Stroke(width = 2.5.dp.toPx())
        when (cutout.shape) {
            SpotlightShape.ROUNDED_RECT -> {
                val clampedR = radius.coerceIn(0f, minOf(animatedRect.width, animatedRect.height) / 2f)
                val corner = CornerRadius(clampedR, clampedR)
                drawRoundRect(
                    color = glowColor,
                    topLeft = Offset(animatedRect.left, animatedRect.top),
                    size = animatedRect.size,
                    cornerRadius = corner,
                    style = glowStroke,
                )
                drawRoundRect(
                    color = ringColor,
                    topLeft = Offset(animatedRect.left, animatedRect.top),
                    size = animatedRect.size,
                    cornerRadius = corner,
                    style = ringStroke,
                )
            }
            SpotlightShape.CIRCLE -> {
                val circleR = maxOf(animatedRect.width, animatedRect.height) / 2f
                val center = animatedRect.center
                drawCircle(
                    color = glowColor,
                    radius = circleR,
                    center = center,
                    style = glowStroke,
                )
                drawCircle(
                    color = ringColor,
                    radius = circleR,
                    center = center,
                    style = ringStroke,
                )
            }
        }
    }
}

@Composable
private fun SpotlightCutoutPointerBlockers(
    viewportSize: IntSize,
    holeRect: Rect,
) {
    val density = LocalDensity.current
    val vpW = viewportSize.width
    val vpH = viewportSize.height
    val hL = holeRect.left.roundToInt().coerceIn(0, vpW)
    val hT = holeRect.top.roundToInt().coerceIn(0, vpH)
    val hR = holeRect.right.roundToInt().coerceIn(hL, vpW)
    val hB = holeRect.bottom.roundToInt().coerceIn(hT, vpH)

    Box(modifier = Modifier.fillMaxSize()) {
        // Top blocker: full width, 0..hT
        if (hT > 0) {
            Box(
                modifier = Modifier
                    .align(AbsoluteAlignment.TopLeft)
                    .size(
                        width = with(density) { vpW.toDp() },
                        height = with(density) { hT.toDp() },
                    )
                    .blockAllPointers(),
            )
        }
        // Bottom blocker: full width, hB..vpH
        val bottomH = vpH - hB
        if (bottomH > 0) {
            Box(
                modifier = Modifier
                    .align(AbsoluteAlignment.TopLeft)
                    .absoluteOffset { IntOffset(0, hB) }
                    .size(
                        width = with(density) { vpW.toDp() },
                        height = with(density) { bottomH.toDp() },
                    )
                    .blockAllPointers(),
            )
        }
        val midH = hB - hT
        if (midH > 0) {
            // Left blocker: 0..hL, hT..hB
            if (hL > 0) {
                Box(
                    modifier = Modifier
                        .align(AbsoluteAlignment.TopLeft)
                        .absoluteOffset { IntOffset(0, hT) }
                        .size(
                            width = with(density) { hL.toDp() },
                            height = with(density) { midH.toDp() },
                        )
                        .blockAllPointers(),
                )
            }
            // Right blocker: hR..vpW, hT..hB
            val rightW = vpW - hR
            if (rightW > 0) {
                Box(
                    modifier = Modifier
                        .align(AbsoluteAlignment.TopLeft)
                        .absoluteOffset { IntOffset(hR, hT) }
                        .size(
                            width = with(density) { rightW.toDp() },
                            height = with(density) { midH.toDp() },
                        )
                        .blockAllPointers(),
                )
            }
        }
    }
}

private fun Modifier.blockAllPointers(): Modifier = this.pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Main)
            event.changes.forEach { change -> change.consume() }
        }
    }
}

/**
 * Elevated floating coach-mark card with module badge, step progress bar, structured
 * "What it is / What you're doing / Why it matters" sections, optional visual slot, and footer CTAs.
 */
@Composable
public fun PosCoachMarkCard(
    step: PosSpotlightStepUi,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onSkip: () -> Unit,
    onRestart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUkkeraTokens.current
    val safeTotal = step.totalSteps.coerceAtLeast(1)
    val targetProgress = (step.stepNumber.toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = tokens.motion.baseMs),
        label = "spotlight-progress",
    )

    Surface(
        modifier = modifier
            .widthIn(max = 380.dp)
            .fillMaxWidth()
            .testTag("spotlight-card"),
        color = tokens.surface.raised,
        contentColor = tokens.text.primary,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.5.dp, tokens.brand.containerBorder),
        shadowElevation = 12.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Header row: Module badge pill + Step counter + compact Restart button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    color = tokens.brand.container,
                    shape = RoundedCornerShape(tokens.radius.pill),
                    border = BorderStroke(1.dp, tokens.brand.containerBorder),
                ) {
                    Text(
                        text = step.moduleBadge,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.brand.onContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                Text(
                    text = step.stepCounterText,
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.text.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                PosTopBarIconButton(
                    glyph = Glyph.REFRESH,
                    contentDescription = step.restartLabel,
                    onClick = onRestart,
                    modifier = Modifier.testTag("spotlight-restart"),
                )
            }

            // Linear step progress bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(tokens.radius.pill))
                    .background(tokens.surface.sunken),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedProgress)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(tokens.radius.pill))
                        .background(tokens.brand.primary),
                )
            }

            // Scrollable content body so compact phones never clip the footer
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = step.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = tokens.text.primary,
                    modifier = Modifier.semantics { heading() },
                )

                if (step.whatText.isNotBlank()) {
                    CoachInfoBlock(
                        glyph = Glyph.INFO,
                        label = step.whatLabel,
                        body = step.whatText,
                        iconBg = tokens.brand.container,
                        iconTint = tokens.brand.primary,
                    )
                }

                if (step.actionText.isNotBlank()) {
                    CoachInfoBlock(
                        glyph = Glyph.PLAY,
                        label = step.actionLabel,
                        body = step.actionText,
                        iconBg = tokens.status.success.surface,
                        iconTint = tokens.status.success.main,
                    )
                }

                if (step.whyText.isNotBlank()) {
                    CoachInfoBlock(
                        glyph = Glyph.SHIELD,
                        label = step.whyLabel,
                        body = step.whyText,
                        iconBg = tokens.surface.sunken,
                        iconTint = tokens.text.secondary,
                    )
                }

                if (step.visualContent != null) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = tokens.surface.sunken,
                        shape = RoundedCornerShape(tokens.radius.xl),
                        border = BorderStroke(1.dp, tokens.border.subtle),
                    ) {
                        Box(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                            step.visualContent.invoke()
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = tokens.border.subtle)

            // Footer CTA row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    onClick = onSkip,
                    modifier = Modifier
                        .touchTarget()
                        .testTag("spotlight-skip"),
                ) {
                    Text(
                        text = step.skipLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = tokens.text.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                if (step.canGoBack) {
                    PosSecondaryButton(
                        text = step.backLabel,
                        onClick = onBack,
                        modifier = Modifier.testTag("spotlight-back"),
                    )
                }
                if (step.isLastStep) {
                    PosSuccessButton(
                        text = step.nextLabel,
                        onClick = onNext,
                        glyph = Glyph.CHECK,
                        modifier = Modifier.testTag("spotlight-next"),
                    )
                } else {
                    PosPrimaryButton(
                        text = step.nextLabel,
                        onClick = onNext,
                        modifier = Modifier.testTag("spotlight-next"),
                    )
                }
            }
        }
    }
}

@Composable
private fun CoachInfoBlock(
    glyph: Glyph,
    label: String,
    body: String,
    iconBg: Color,
    iconTint: Color,
) {
    val tokens = LocalUkkeraTokens.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Surface(
            color = iconBg,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.padding(top = 2.dp),
        ) {
            PosIcon(
                glyph = glyph,
                tint = iconTint,
                modifier = Modifier.padding(6.dp).size(14.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = tokens.text.secondary,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = tokens.text.primary,
            )
        }
    }
}
