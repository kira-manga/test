package com.ukkera.pos.app.setup

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.ukkera.pos.app.ui.AppLanguage
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.Rule

/**
 * Supporting (self-authored) check: one platform Back input, whatever the host, does exactly what
 * the visible setup Back does, once, and falls through to the host when a screen offers no Back.
 */
class SetupNativeBackUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun platformBackMatchesVisibleBackAndIsNeverHandledTwice() {
        var hostBack = 0
        var setupBack = 0
        var shown by mutableStateOf(true)
        val hostDispatcher = NavigationEventDispatcher(onBackCompletedFallback = { hostBack++ })
        val input = DirectNavigationEventInput()
        hostDispatcher.addInput(input)
        val host = object : NavigationEventDispatcherOwner {
            override val navigationEventDispatcher = hostDispatcher
        }
        compose.setContent {
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides host) {
                if (shown) LocalSetupConnectionScreen(
                    phase = LocalSetupConnectionPhase.UNAVAILABLE,
                    language = AppLanguage.ENGLISH,
                    onLanguageChange = {},
                    onRetry = null,
                    onBack = { setupBack++ },
                )
            }
        }
        compose.onNodeWithText("Back to device choices").assertIsDisplayed().performClick()
        assertEquals(1, setupBack)

        compose.runOnIdle { input.backCompleted() }
        compose.runOnIdle { assertEquals(2 to 0, setupBack to hostBack) }

        compose.runOnIdle { shown = false }
        compose.runOnIdle { input.backCompleted() }
        compose.runOnIdle { assertEquals(2 to 1, setupBack to hostBack) }
    }
}
