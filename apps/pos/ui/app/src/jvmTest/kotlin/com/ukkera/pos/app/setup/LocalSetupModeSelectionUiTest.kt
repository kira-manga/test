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

/** Rendered Compose verification for #434 (distinct Arabic and English synthetic training slot choices). */
class LocalSetupModeSelectionUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun syntheticTrainingSlotsIdentifyEachSlotAndNonLiveMeaningInBothLanguages() {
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

        // English preserves exact slot labels and identities.
        val firstSlot = LocalTrainingCompositionSlot.entries[0]
        val secondSlot = LocalTrainingCompositionSlot.entries[1]
        compose.onNodeWithText("LIVE production setup").assertIsDisplayed()
        compose.onNodeWithText("SYNTHETIC TRAINING 1 - NOT LIVE").assertIsDisplayed().performClick()
        compose.onNodeWithText("SYNTHETIC TRAINING 2 - NOT LIVE").assertIsDisplayed().performClick()
        assertEquals(listOf(firstSlot, secondSlot), selectedSlots)
        assertEquals(0, liveClicks)

        // Switch to Arabic: each synthetic training slot displays distinct Arabic synthetic/non-live text.
        compose.onNodeWithText("العربية").assertIsDisplayed().performClick()
        compose.onNodeWithText("إعداد الإنتاج المباشر").assertIsDisplayed()
        compose.onNodeWithText("تدريب اصطناعي 1 — غير مباشر (SYNTHETIC TRAINING 1 - NOT LIVE)")
            .assertIsDisplayed()
            .performClick()
        compose.onNodeWithText("تدريب اصطناعي 2 — غير مباشر (SYNTHETIC TRAINING 2 - NOT LIVE)")
            .assertIsDisplayed()
            .performClick()
        assertEquals(listOf(firstSlot, secondSlot, firstSlot, secondSlot), selectedSlots)

        // Back button invokes onBack without opening live or adding another training selection.
        compose.onNodeWithText("العودة إلى خيارات الجهاز").assertIsDisplayed().performClick()
        assertEquals(1, backClicks)
        assertEquals(0, liveClicks)
        assertEquals(4, selectedSlots.size)
    }
}
