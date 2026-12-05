package com.ukkera.pos.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.BackCoordinator
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.SecurityRoot
import org.junit.After
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Rendered Compose/Nav3 regression tests for #457 (duplicate saveable-state key on review close) and #467 (originating CloseHost callback). */
class DesktopCloseConfirmationUiTest {
    @get:Rule val compose = createComposeRule()
    private var runtime: UkkeraRuntime? = null
    private val platform = PlatformCapabilities(PlatformFamily.DESKTOP)

    @After fun closeRuntime() {
        runtime?.let { value -> compose.runOnUiThread { value.close() } }
    }

    @Test fun closingFromReviewedTrainingBasketShowsSingleGuardPreservesDraftAndClosesHostOnce() {
        val app = UkkeraRuntime(AppDependencies(platform = platform)).also { runtime = it }
        app.openTraining(company = false, app.navigator.token())
        val windowCloseCount = AtomicInteger(0)
        val returnToChoicesCount = AtomicInteger(0)

        compose.setContent {
            UkkeraApp(app, onExitRequest = { returnToChoicesCount.incrementAndGet() })
        }

        compose.onNodeWithContentDescription("Add Fresh milk").assertIsDisplayed().performClick()
        compose.onNodeWithText("Review training total").assertIsDisplayed().performClick()
        compose.onNodeWithText("Review, before you collect").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(AppRoute.QuotePreview, app.navigator.state.value.activeEntry.route)
            assertTrue(BackCoordinator.allowsPredictivePreview(app.navigator.state.value))
        }

        // Request native window Close while predictive back preview is active on the review screen.
        compose.runOnUiThread {
            app.navigate(NavigationAction.CloseHost, app.navigator.token()) {
                windowCloseCount.incrementAndGet()
            }
        }
        compose.onNodeWithText("Leave this draft?").assertIsDisplayed()
        compose.runOnIdle {
            assertNotNull(app.navigator.state.value.confirmation)
            assertFalse(BackCoordinator.allowsPredictivePreview(app.navigator.state.value))
        }

        // Keep working preserves quote, basket and review route without firing either callback.
        compose.onNodeWithText("Keep working").assertIsDisplayed().performClick()
        compose.onNodeWithText("Review, before you collect").assertIsDisplayed()
        compose.runOnIdle {
            assertNull(app.navigator.state.value.confirmation)
            assertEquals(AppRoute.QuotePreview, app.navigator.state.value.activeEntry.route)
            assertEquals(1, app.rootScope.session.training!!.basket.value.count)
            assertEquals(0, windowCloseCount.get())
            assertEquals(0, returnToChoicesCount.get())
        }

        // Second native window Close + Discard and leave invokes the originating CloseHost exit once.
        compose.runOnUiThread {
            app.navigate(NavigationAction.CloseHost, app.navigator.token()) {
                windowCloseCount.incrementAndGet()
            }
        }
        compose.onNodeWithText("Discard and leave").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, windowCloseCount.get())
            assertEquals(0, returnToChoicesCount.get())
        }
    }

    @Test fun closingFromCashierBeforeReviewHonorsOriginatingWindowCloseAfterKeepWorking() {
        val app = UkkeraRuntime(AppDependencies(platform = platform)).also { runtime = it }
        app.openTraining(company = false, app.navigator.token())
        val windowCloseCount = AtomicInteger(0)
        val returnToChoicesCount = AtomicInteger(0)

        compose.setContent {
            UkkeraApp(app, onExitRequest = { returnToChoicesCount.incrementAndGet() })
        }

        compose.onNodeWithContentDescription("Add Fresh milk").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(AppRoute.Cashier, app.navigator.state.value.activeEntry.route)
            assertEquals(1, app.rootScope.session.training!!.basket.value.count)
        }

        compose.runOnUiThread {
            app.navigate(NavigationAction.CloseHost, app.navigator.token()) {
                windowCloseCount.incrementAndGet()
            }
        }
        compose.onNodeWithText("Keep working").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, app.rootScope.session.training!!.basket.value.count)
            assertEquals(0, windowCloseCount.get())
            assertEquals(0, returnToChoicesCount.get())
        }

        compose.runOnUiThread {
            app.navigate(NavigationAction.CloseHost, app.navigator.token()) {
                windowCloseCount.incrementAndGet()
            }
        }
        compose.onNodeWithText("Discard and leave").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, windowCloseCount.get())
            assertEquals(0, returnToChoicesCount.get())
        }
    }

    @Test fun cancelledCloseHostDoesNotLeakIntoLaterBackOrExitWorkspaceConfirmation() {
        val app = UkkeraRuntime(AppDependencies(platform = platform)).also { runtime = it }
        app.openTraining(company = false, app.navigator.token())
        val windowCloseCount = AtomicInteger(0)
        val returnToChoicesCount = AtomicInteger(0)

        compose.setContent {
            UkkeraApp(app, onExitRequest = { returnToChoicesCount.incrementAndGet() })
        }

        compose.onNodeWithContentDescription("Add Fresh milk").assertIsDisplayed().performClick()
        compose.runOnUiThread {
            app.navigate(NavigationAction.SelectArea(AppArea.ORDERS), app.navigator.token())
            app.navigate(NavigationAction.SelectArea(AppArea.CASHIER), app.navigator.token())
        }
        compose.onNodeWithText("Review training total").assertIsDisplayed().performClick()
        compose.onNodeWithText("Review, before you collect").assertIsDisplayed()

        // Cancel a CloseHost confirmation, then use normal Back and ExitWorkspace.
        compose.runOnUiThread {
            app.navigate(NavigationAction.CloseHost, app.navigator.token()) {
                windowCloseCount.incrementAndGet()
            }
        }
        compose.onNodeWithText("Keep working").assertIsDisplayed().performClick()
        compose.runOnUiThread {
            app.navigate(NavigationAction.Back, app.navigator.token()) {
                returnToChoicesCount.incrementAndGet()
            }
        }
        compose.runOnIdle {
            assertEquals(AppRoute.Cashier, app.navigator.state.value.activeEntry.route)
            assertEquals(0, windowCloseCount.get())
        }

        compose.runOnUiThread {
            app.navigate(NavigationAction.ExitWorkspace, app.navigator.token()) {
                returnToChoicesCount.incrementAndGet()
            }
        }
        compose.onNodeWithText("Discard and leave").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(SecurityRoot.BOOTSTRAP, app.navigator.state.value.root)
            assertEquals(0, windowCloseCount.get())
        }
    }
}
