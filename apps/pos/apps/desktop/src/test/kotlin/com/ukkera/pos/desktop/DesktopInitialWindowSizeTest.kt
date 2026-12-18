package com.ukkera.pos.desktop

import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopInitialWindowSizeTest {
    @Test
    fun clampsWindowToSmallerWorkArea() {
        assertEquals(1024 to 720, clampedDesktopWindowSize(availableWidthDp = 1024, availableHeightDp = 720))
        assertEquals(1320 to 728, clampedDesktopWindowSize(availableWidthDp = 1366, availableHeightDp = 728))
    }

    @Test
    fun preservesPreferredSizeOnLargerDisplays() {
        assertEquals(1320 to 860, clampedDesktopWindowSize(availableWidthDp = 1920, availableHeightDp = 1040))
        assertEquals(1320 to 860, clampedDesktopWindowSize(availableWidthDp = 1440, availableHeightDp = 900))
    }

    @Test
    fun fallsBackToPreferredSizeWhenBoundsUnavailableOrNonPositive() {
        assertEquals(1320 to 860, clampedDesktopWindowSize(availableWidthDp = null, availableHeightDp = null))
        assertEquals(1320 to 860, clampedDesktopWindowSize(availableWidthDp = 0, availableHeightDp = -10))
    }
}
