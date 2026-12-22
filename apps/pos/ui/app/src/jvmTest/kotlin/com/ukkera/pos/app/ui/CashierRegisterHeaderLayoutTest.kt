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
 * Verifies the decluttered commercial cashier register header stacks cleanly on compact phone
 * widths (e.g., 402dp iPhone) in both English and Arabic, shows live auto-sync status instead of
 * manual Refresh / Advanced clutter during normal selling, and surfaces recovery automatically
 * when pending operations require attention.
 */
class CashierRegisterHeaderLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun compactPhoneWidthStacksTitleAboveLiveSyncAndRecoveryWithoutOverlapInEnglish() {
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
                                onOpenAdvanced = { advancedClicks++ },
                                hasPendingRecovery = true,
                            )
                        }
                    }
                }
            }
        }

        val titleNode = compose.onNodeWithText("Cashier register").assertIsDisplayed()
        val syncNode = compose.onNodeWithText("Live sync").assertIsDisplayed()
        val resolveNode = compose.onNodeWithText("Resolve now").assertIsDisplayed()
        compose.onNodeWithText("Refresh current data").assertDoesNotExist()
        compose.onNodeWithText("Advanced / Recovery").assertDoesNotExist()

        val titleBounds = titleNode.fetchSemanticsNode().boundsInRoot
        val syncBounds = syncNode.fetchSemanticsNode().boundsInRoot
        val resolveBounds = resolveNode.fetchSemanticsNode().boundsInRoot

        assertTrue(
            titleBounds.width > titleBounds.height * 2f,
            "Compact title must render horizontally without single-character vertical wrap: $titleBounds",
        )
        assertTrue(
            titleBounds.bottom <= syncBounds.top + 1f,
            "Live sync badge must sit cleanly below stacked title on compact widths: title=$titleBounds sync=$syncBounds",
        )
        assertTrue(
            titleBounds.bottom <= resolveBounds.top + 1f,
            "Recovery action must sit cleanly below stacked title: title=$titleBounds resolve=$resolveBounds",
        )

        resolveNode.performClick()
        assertEquals(1, advancedClicks)
    }

    @Test
    fun compactPhoneWidthStacksTitleAboveLiveSyncInArabicRtl() {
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
                                hasPendingRecovery = false,
                            )
                        }
                    }
                }
            }
        }

        val titleBounds = compose.onNodeWithText("شاشة الكاشير").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val syncBounds = compose.onNodeWithText("مزامنة تلقائية").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        compose.onNodeWithText("متقدم / الاسترداد").assertDoesNotExist()
        assertTrue(
            titleBounds.width > titleBounds.height * 1.5f,
            "Compact Arabic title must render horizontally without vertical wrap: $titleBounds",
        )
        assertTrue(
            titleBounds.bottom <= syncBounds.top + 1f,
            "Arabic live sync pill must sit cleanly below stacked title on compact widths: title=$titleBounds sync=$syncBounds",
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
                                hasPendingRecovery = false,
                            )
                        }
                    }
                }
            }
        }

        val titleBounds = compose.onNodeWithText("Cashier register").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val syncBounds = compose.onNodeWithText("Live sync").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        compose.onNodeWithText("Refresh current data").assertDoesNotExist()
        compose.onNodeWithText("Advanced / Recovery").assertDoesNotExist()
        assertTrue(
            titleBounds.right <= syncBounds.left + 1f,
            "Wide desktop header must place live sync pill to the right of title: title=$titleBounds sync=$syncBounds",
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
