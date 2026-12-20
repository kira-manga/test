package com.ukkera.pos.app.setup

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals

/** Rendered Compose verification for #434 (live setup and a single isolated demo). */
class LocalSetupModeSelectionUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun demoUsesPrimarySlotAndNeverOpensLiveSetupInEitherLanguage() {
        var language by mutableStateOf(AppLanguage.ENGLISH)
        var liveClicks = 0
        var backClicks = 0
        val selectedSlots = mutableListOf<LocalTrainingCompositionSlot>()

        compose.setContent {
            LocalSetupModeSelectionScreen(
                language = language,
                onLanguageChange = { language = it },
                onLive = { liveClicks++ },
                onTraining = { selectedSlots += it },
                onBack = { backClicks++ },
            )
        }

        val firstSlot = LocalTrainingCompositionSlot.entries.first()
        compose.onNodeWithText("Branch Setup").assertIsDisplayed()
        compose.onNodeWithText("Try Demo Mode").assertIsDisplayed().performClick()
        assertEquals(listOf(firstSlot), selectedSlots)
        assertEquals(0, liveClicks)

        compose.onNodeWithText("العربية").assertIsDisplayed().performClick()
        compose.onNodeWithText("إعداد الفرع").assertIsDisplayed()
        compose.onNodeWithText("تجربة الوضع التجريبي").assertIsDisplayed().performClick()
        assertEquals(listOf(firstSlot, firstSlot), selectedSlots)

        // Back button invokes onBack without opening live or adding another training selection.
        compose.onNodeWithText("العودة إلى خيارات الجهاز").assertIsDisplayed().performClick()
        assertEquals(1, backClicks)
        assertEquals(0, liveClicks)
        assertEquals(2, selectedSlots.size)
    }
}
