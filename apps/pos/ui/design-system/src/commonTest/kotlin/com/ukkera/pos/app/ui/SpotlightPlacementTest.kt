package com.ukkera.pos.app.ui

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpotlightPlacementTest {

    @Test
    fun autoPrefersBottomWhenTargetIsNearTop() {
        val viewport = IntSize(1280, 800)
        val card = IntSize(360, 260)
        val target = Rect(left = 400f, top = 40f, right = 600f, bottom = 100f)

        val result = computeCoachCardPlacement(
            targetRect = target,
            viewportSize = viewport,
            cardSize = card,
            preferred = SpotlightPlacement.AUTO,
            isRtl = false,
            marginPx = 16,
            gapPx = 12,
            bottomSafeInsetPx = 0,
        )

        assertEquals(SpotlightPlacement.BOTTOM, result.resolvedSide)
        assertEquals(112, result.offset.y)
        assertEquals(320, result.offset.x) // centered around target center x = 500
        assertEquals(1248, result.maxWidthPx)
    }

    @Test
    fun autoChoosesTopWhenTargetIsNearBottom() {
        val viewport = IntSize(1280, 800)
        val card = IntSize(360, 260)
        val target = Rect(left = 400f, top = 660f, right = 600f, bottom = 740f)

        val result = computeCoachCardPlacement(
            targetRect = target,
            viewportSize = viewport,
            cardSize = card,
            preferred = SpotlightPlacement.AUTO,
            isRtl = false,
            marginPx = 16,
            gapPx = 12,
            bottomSafeInsetPx = 0,
        )

        assertEquals(SpotlightPlacement.TOP, result.resolvedSide)
        assertEquals(660 - 12 - 260, result.offset.y)
        assertEquals(320, result.offset.x)
    }

    @Test
    fun autoChoosesEndForTallLeftRailInLtrAndStartForTallRightPanelInLtr() {
        val viewport = IntSize(1280, 800)
        val card = IntSize(360, 300)

        val leftRail = Rect(left = 0f, top = 40f, right = 240f, bottom = 760f)
        val ltrLeftResult = computeCoachCardPlacement(
            targetRect = leftRail,
            viewportSize = viewport,
            cardSize = card,
            preferred = SpotlightPlacement.AUTO,
            isRtl = false,
            marginPx = 16,
            gapPx = 12,
            bottomSafeInsetPx = 0,
        )
        assertEquals(SpotlightPlacement.END, ltrLeftResult.resolvedSide)
        assertEquals(252, ltrLeftResult.offset.x)

        val rightPanel = Rect(left = 1000f, top = 40f, right = 1280f, bottom = 760f)
        val ltrRightResult = computeCoachCardPlacement(
            targetRect = rightPanel,
            viewportSize = viewport,
            cardSize = card,
            preferred = SpotlightPlacement.AUTO,
            isRtl = false,
            marginPx = 16,
            gapPx = 12,
            bottomSafeInsetPx = 0,
        )
        assertEquals(SpotlightPlacement.START, ltrRightResult.resolvedSide)
        assertEquals(1000 - 12 - 360, ltrRightResult.offset.x)
    }

    @Test
    fun ltrAndRtlMirrorStartAndEndCorrectly() {
        val viewport = IntSize(1280, 800)
        val card = IntSize(320, 260)
        val centerTarget = Rect(left = 540f, top = 260f, right = 740f, bottom = 460f)

        val ltrEnd = computeCoachCardPlacement(
            targetRect = centerTarget,
            viewportSize = viewport,
            cardSize = card,
            preferred = SpotlightPlacement.END,
            isRtl = false,
            marginPx = 16,
            gapPx = 12,
            bottomSafeInsetPx = 0,
        )
        assertEquals(SpotlightPlacement.END, ltrEnd.resolvedSide)
        assertEquals(752, ltrEnd.offset.x) // physically to the right of target

        val rtlEnd = computeCoachCardPlacement(
            targetRect = centerTarget,
            viewportSize = viewport,
            cardSize = card,
            preferred = SpotlightPlacement.END,
            isRtl = true,
            marginPx = 16,
            gapPx = 12,
            bottomSafeInsetPx = 0,
        )
        assertEquals(SpotlightPlacement.END, rtlEnd.resolvedSide)
        assertEquals(540 - 12 - 320, rtlEnd.offset.x) // physically to the left of target in RTL

        val ltrStart = computeCoachCardPlacement(
            targetRect = centerTarget,
            viewportSize = viewport,
            cardSize = card,
            preferred = SpotlightPlacement.START,
            isRtl = false,
            marginPx = 16,
            gapPx = 12,
            bottomSafeInsetPx = 0,
        )
        assertEquals(SpotlightPlacement.START, ltrStart.resolvedSide)
        assertEquals(540 - 12 - 320, ltrStart.offset.x) // physically to the left of target in LTR

        val rtlStart = computeCoachCardPlacement(
            targetRect = centerTarget,
            viewportSize = viewport,
            cardSize = card,
            preferred = SpotlightPlacement.START,
            isRtl = true,
            marginPx = 16,
            gapPx = 12,
            bottomSafeInsetPx = 0,
        )
        assertEquals(SpotlightPlacement.START, rtlStart.resolvedSide)
        assertEquals(752, rtlStart.offset.x) // physically to the right of target in RTL
    }

    @Test
    fun rtlTallRightRailUsesEndToPlaceCardPhysicallyLeft() {
        val viewport = IntSize(1280, 800)
        val card = IntSize(360, 300)
        val rtlSidebar = Rect(left = 1040f, top = 40f, right = 1280f, bottom = 760f)

        val result = computeCoachCardPlacement(
            targetRect = rtlSidebar,
            viewportSize = viewport,
            cardSize = card,
            preferred = SpotlightPlacement.AUTO,
            isRtl = true,
            marginPx = 16,
            gapPx = 12,
            bottomSafeInsetPx = 0,
        )

        assertEquals(SpotlightPlacement.END, result.resolvedSide)
        assertEquals(1040 - 12 - 360, result.offset.x)
    }

    @Test
    fun compactPhoneClampsToMarginsAndAvoidsBottomNavSafeInset() {
        val phoneViewport = IntSize(412, 915)
        val card = IntSize(380, 300)
        val margin = 16
        val bottomBarInset = 80
        // Target sits in lower-middle where BOTTOM would collide with the 80px bottom bar
        val target = Rect(left = 8f, top = 500f, right = 120f, bottom = 560f)

        val result = computeCoachCardPlacement(
            targetRect = target,
            viewportSize = phoneViewport,
            cardSize = card,
            preferred = SpotlightPlacement.AUTO,
            isRtl = false,
            marginPx = margin,
            gapPx = 12,
            bottomSafeInsetPx = bottomBarInset,
        )

        assertEquals(SpotlightPlacement.TOP, result.resolvedSide)
        assertEquals(margin, result.offset.x) // clamped from left edge
        assertEquals(500 - 12 - 300, result.offset.y)
        assertTrue(result.offset.y >= margin)
        assertTrue(result.offset.y + card.height <= phoneViewport.height - margin - bottomBarInset)
        assertEquals(phoneViewport.width - margin * 2, result.maxWidthPx)
    }

    @Test
    fun compactPhoneClampsRightEdgeOverflow() {
        val phoneViewport = IntSize(412, 915)
        val card = IntSize(360, 240)
        val margin = 16
        val targetNearRightEdge = Rect(left = 340f, top = 80f, right = 404f, bottom = 132f)

        val result = computeCoachCardPlacement(
            targetRect = targetNearRightEdge,
            viewportSize = phoneViewport,
            cardSize = card,
            preferred = SpotlightPlacement.AUTO,
            isRtl = false,
            marginPx = margin,
            gapPx = 12,
            bottomSafeInsetPx = 80,
        )

        assertEquals(SpotlightPlacement.BOTTOM, result.resolvedSide)
        assertEquals(phoneViewport.width - margin - card.width, result.offset.x)
        assertTrue(result.offset.x >= margin)
        assertTrue(result.offset.x + card.width <= phoneViewport.width - margin)
    }

    @Test
    fun nullTargetFallsBackToCenteredWithinSafeViewport() {
        val phoneViewport = IntSize(412, 915)
        val card = IntSize(360, 280)
        val margin = 16
        val bottomInset = 80

        val result = computeCoachCardPlacement(
            targetRect = null,
            viewportSize = phoneViewport,
            cardSize = card,
            preferred = SpotlightPlacement.AUTO,
            isRtl = false,
            marginPx = margin,
            gapPx = 12,
            bottomSafeInsetPx = bottomInset,
        )

        assertEquals(SpotlightPlacement.CENTER, result.resolvedSide)
        val usableWidth = phoneViewport.width - margin * 2
        val usableHeight = phoneViewport.height - margin * 2 - bottomInset
        assertEquals(margin + (usableWidth - card.width) / 2, result.offset.x)
        assertEquals(margin + (usableHeight - card.height) / 2, result.offset.y)
        assertTrue(result.offset.y + card.height <= phoneViewport.height - margin - bottomInset)
    }

    @Test
    fun oversizedTargetFallsBackToCenterWhenNoSideFits() {
        val phoneViewport = IntSize(412, 915)
        val card = IntSize(360, 320)
        val hugeTarget = Rect(left = 20f, top = 80f, right = 392f, bottom = 760f)

        val result = computeCoachCardPlacement(
            targetRect = hugeTarget,
            viewportSize = phoneViewport,
            cardSize = card,
            preferred = SpotlightPlacement.AUTO,
            isRtl = false,
            marginPx = 16,
            gapPx = 12,
            bottomSafeInsetPx = 80,
        )

        assertEquals(SpotlightPlacement.CENTER, result.resolvedSide)
        assertTrue(result.offset.x >= 16)
        assertTrue(result.offset.y >= 16)
        assertTrue(result.offset.y + card.height <= phoneViewport.height - 16 - 80)
    }

    @Test
    fun explicitTopFallsBackToBottomWhenTargetIsTooCloseToTopEdge() {
        val viewport = IntSize(1280, 800)
        val card = IntSize(360, 260)
        val topTarget = Rect(left = 400f, top = 24f, right = 600f, bottom = 84f)

        val result = computeCoachCardPlacement(
            targetRect = topTarget,
            viewportSize = viewport,
            cardSize = card,
            preferred = SpotlightPlacement.TOP,
            isRtl = false,
            marginPx = 16,
            gapPx = 12,
            bottomSafeInsetPx = 0,
        )

        assertEquals(SpotlightPlacement.BOTTOM, result.resolvedSide)
        assertEquals(96, result.offset.y)
    }

    @Test
    fun explicitCenterAlwaysCentersEvenWhenSidesHaveSpace() {
        val viewport = IntSize(1280, 800)
        val card = IntSize(360, 260)
        val target = Rect(left = 100f, top = 40f, right = 260f, bottom = 90f)

        val result = computeCoachCardPlacement(
            targetRect = target,
            viewportSize = viewport,
            cardSize = card,
            preferred = SpotlightPlacement.CENTER,
            isRtl = false,
            marginPx = 16,
            gapPx = 12,
            bottomSafeInsetPx = 0,
        )

        assertEquals(SpotlightPlacement.CENTER, result.resolvedSide)
        assertEquals((1280 - 360) / 2, result.offset.x)
        assertEquals((800 - 260) / 2, result.offset.y)
    }

    @Test
    fun registryReturnsNullForUnknownAnchorAndUnregisterIsSafe() {
        val registry = SpotlightAnchorRegistry()
        assertNull(registry.boundsFor("missing-anchor"))
        registry.unregister("missing-anchor")
        assertNull(registry.boundsFor("missing-anchor"))
    }

    @Test
    fun trainingGlyphsAreRegisteredInGlyphEnum() {
        val required = setOf(
            Glyph.HELP,
            Glyph.PLAY,
            Glyph.COMPASS,
            Glyph.BOOK_OPEN,
            Glyph.ARROW_FORWARD,
            Glyph.ARROW_BACK,
        )
        assertTrue(Glyph.entries.containsAll(required))
        assertEquals(45, Glyph.entries.size)
    }
}
