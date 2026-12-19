package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Verifies the cashier register header stacks cleanly on compact phone widths (e.g., 402dp iPhone)
 * instead of crushing the title into single-character vertical columns next to action buttons,
 * while preserving the horizontal row on wide tablet/desktop layouts in both English and Arabic.
 */
class CashierRegisterHeaderLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun compactPhoneWidthStacksTitleAboveActionButtonsWithoutOverlapInEnglish() {
        var refreshClicks = 0
        var advancedClicks = 0
        compose.setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides AppLanguage.ENGLISH,
                LocalLayoutDirection provides AppLanguage.ENGLISH.direction,
            ) {
                PosTheme {
                    Box(Modifier.size(402.dp, 400.dp)) {
                        BoxWithConstraints(Modifier.fillMaxWidth().padding(14.dp)) {
                            CashierRegisterHeader(
                                wideHeader = cashierRegisterUsesWideHeader(maxWidth.value, LocalDensity.current.fontScale),
                                busy = false,
                                onRefresh = { refreshClicks++ },
                                onOpenAdvanced = { advancedClicks++ },
                            )
                        }
                    }
                }
            }
        }

        val titleNode = compose.onNodeWithText("Cashier register").assertIsDisplayed()
        val refreshNode = compose.onNodeWithText("Refresh current data").assertIsDisplayed()
        val advancedNode = compose.onNodeWithText("Advanced / Recovery").assertIsDisplayed()

        val titleBounds = titleNode.fetchSemanticsNode().boundsInRoot
        val refreshBounds = refreshNode.fetchSemanticsNode().boundsInRoot
        val advancedBounds = advancedNode.fetchSemanticsNode().boundsInRoot

        assertTrue(
            titleBounds.width > titleBounds.height * 2f,
            "Compact title must render horizontally without single-character vertical wrap: $titleBounds",
        )
        assertTrue(
            titleBounds.bottom <= refreshBounds.top + 1f,
            "Action buttons must sit cleanly below stacked title on compact widths: title=$titleBounds refresh=$refreshBounds",
        )
        assertTrue(
            titleBounds.bottom <= advancedBounds.top + 1f,
            "Advanced/Recovery button must sit cleanly below stacked title: title=$titleBounds advanced=$advancedBounds",
        )

        refreshNode.performClick()
        advancedNode.performClick()
        assertEquals(1, refreshClicks)
        assertEquals(1, advancedClicks)
    }

    @Test
    fun compactPhoneWidthStacksTitleAboveActionButtonsInArabicRtl() {
        compose.setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides AppLanguage.ARABIC,
                LocalLayoutDirection provides AppLanguage.ARABIC.direction,
            ) {
                PosTheme {
                    Box(Modifier.size(402.dp, 400.dp)) {
                        BoxWithConstraints(Modifier.fillMaxWidth().padding(14.dp)) {
                            CashierRegisterHeader(
                                wideHeader = cashierRegisterUsesWideHeader(maxWidth.value, LocalDensity.current.fontScale),
                                busy = false,
                                onRefresh = {},
                                onOpenAdvanced = {},
                            )
                        }
                    }
                }
            }
        }

        val titleBounds = compose.onNodeWithText("شاشة الكاشير").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val advancedBounds = compose.onNodeWithText("متقدم / الاسترداد").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(
            titleBounds.width > titleBounds.height * 1.5f,
            "Compact Arabic title must render horizontally without vertical wrap: $titleBounds",
        )
        assertTrue(
            titleBounds.bottom <= advancedBounds.top + 1f,
            "Arabic action buttons must sit cleanly below stacked title on compact widths: title=$titleBounds advanced=$advancedBounds",
        )
    }

    @Test
    fun wideDesktopWidthKeepsHorizontalHeaderRow() {
        compose.setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides AppLanguage.ENGLISH,
                LocalLayoutDirection provides AppLanguage.ENGLISH.direction,
            ) {
                PosTheme {
                    Box(Modifier.size(960.dp, 300.dp)) {
                        BoxWithConstraints(Modifier.fillMaxWidth().padding(20.dp)) {
                            CashierRegisterHeader(
                                wideHeader = cashierRegisterUsesWideHeader(maxWidth.value, LocalDensity.current.fontScale),
                                busy = false,
                                onRefresh = {},
                                onOpenAdvanced = {},
                            )
                        }
                    }
                }
            }
        }

        val titleBounds = compose.onNodeWithText("Cashier register").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val refreshBounds = compose.onNodeWithText("Refresh current data").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(
            titleBounds.right <= refreshBounds.left + 1f,
            "Wide desktop header must place actions to the right of title: title=$titleBounds refresh=$refreshBounds",
        )
    }

    @Test
    fun breakpointRespectsLargeFontScale() {
        assertFalse(cashierRegisterUsesWideHeader(402f, 1.0f))
        assertFalse(cashierRegisterUsesWideHeader(700f, 1.3f))
        assertTrue(cashierRegisterUsesWideHeader(640f, 1.0f))
        assertTrue(cashierRegisterUsesWideHeader(960f, 1.0f))
    }
}
