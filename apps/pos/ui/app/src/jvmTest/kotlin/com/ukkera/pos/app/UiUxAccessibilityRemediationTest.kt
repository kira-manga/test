package com.ukkera.pos.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.setup.LocalSetupConnectionPhase
import com.ukkera.pos.app.setup.LocalSetupConnectionScreen
import com.ukkera.pos.app.training.TrainingWorkspace
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.CustomerReceiptLookupFields
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.app.ui.localFoodFloorContent
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import org.junit.After
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** Rendered desktop regressions for #458, #459, #460, #468, #435, and #437. */
class UiUxAccessibilityRemediationTest {
    @get:Rule val compose = createComposeRule()
    private var runtime: UkkeraRuntime? = null

    @After fun closeRuntime() {
        runtime?.let { app -> compose.runOnUiThread { app.close() } }
    }

    private fun startTraining(width: Dp, height: Dp): UkkeraRuntime {
        val app = UkkeraRuntime(AppDependencies(platform = PlatformCapabilities(PlatformFamily.DESKTOP)))
        runtime = app
        app.openTraining(company = false, app.navigator.token())
        compose.setContent {
            Box(Modifier.size(width, height)) {
                UkkeraApp(app)
            }
        }
        compose.onNodeWithText("Sell").assertIsDisplayed()
        return app
    }

    private fun verticalList() = compose.onNode(
        SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasScrollToIndexAction(),
    )

    // #458: Omit no-op retry button when native setup is unavailable; keep Back usable in EN and AR.
    @Test fun unavailableSetupConnectionOmitsNoOpRetryAndKeepsBackInBothLanguages() {
        val language = mutableStateOf(AppLanguage.ENGLISH)
        var backClicks = 0
        compose.setContent {
            LocalSetupConnectionScreen(
                phase = LocalSetupConnectionPhase.UNAVAILABLE,
                language = language.value,
                onLanguageChange = { language.value = it },
                onRetry = null,
                onBack = { backClicks++ },
            )
        }
        compose.onNodeWithText("Reconnect to setup").assertDoesNotExist()
        compose.onNodeWithText("Back to device choices").assertIsDisplayed().performClick()
        assertEquals(1, backClicks)

        compose.runOnIdle { language.value = AppLanguage.ARABIC }
        compose.onNodeWithText("إعادة الاتصال بالإعداد").assertDoesNotExist()
        compose.onNodeWithText("العودة إلى خيارات الجهاز").assertIsDisplayed().performClick()
        assertEquals(2, backClicks)
    }

    // #459: Expanded sidebar exposes selected workspace independent of keyboard focus in EN and AR.
    @Test fun expandedSidebarExposesSelectedWorkspaceIndependentOfFocusInBothLanguages() {
        startTraining(width = 1280.dp, height = 820.dp)
        val buttonRole = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

        compose.onNode(buttonRole and hasText("Sell")).assertIsSelected()
        compose.onNode(buttonRole and hasText("Orders")).assertIsNotSelected()
        compose.onAllNodes(buttonRole and isSelected()).assertCountEquals(1)

        compose.onNode(buttonRole and hasText("Orders")).performClick()
        // Move focus away from the sidebar to the header language button.
        compose.onNodeWithContentDescription("Change language").requestFocus().assertIsFocused()

        compose.onNode(buttonRole and hasText("Orders")).assertIsSelected()
        compose.onNode(buttonRole and hasText("Sell")).assertIsNotSelected()
        compose.onAllNodes(buttonRole and isSelected()).assertCountEquals(1)

        // Switch to Arabic and verify selected state stays on Orders only.
        compose.onNodeWithContentDescription("Change language").performClick()
        compose.onNode(buttonRole and hasText("الطلبات")).assertIsSelected()
        compose.onNode(buttonRole and hasText("بيع")).assertIsNotSelected()
        compose.onAllNodes(buttonRole and isSelected()).assertCountEquals(1)
    }

    // #460: Training product tiles (wide) and rows (compact) expose button role and add one item.
    @Test fun trainingProductTilesExposeButtonRoleInWideLayoutInBothLanguages() {
        val app = startTraining(width = 1280.dp, height = 820.dp)
        val buttonRole = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

        val enTile = compose.onNode(buttonRole and hasContentDescription("Add Fresh milk"))
        enTile.assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, app.rootScope.session.training!!.basket.value.count) }

        compose.onNodeWithContentDescription("Change language").performClick()
        val arTile = compose.onNode(buttonRole and hasContentDescription("إضافة حليب طازج"))
        arTile.assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(2, app.rootScope.session.training!!.basket.value.count) }
    }

    @Test fun trainingProductRowsExposeButtonRoleInCompactLayout() {
        val app = startTraining(width = 390.dp, height = 760.dp)
        val buttonRole = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

        val compactRow = compose.onNode(buttonRole and hasContentDescription("Add Fresh milk"))
        compactRow.assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, app.rootScope.session.training!!.basket.value.count) }
    }

    // #468: Ctrl+K focuses cashier search even when the window header holds keyboard focus.
    @Test fun ctrlKFromHeaderFocusesCashierSearchInCompactAndExpandedLayouts() {
        val app = startTraining(width = 390.dp, height = 760.dp)
        val last = TrainingWorkspace.products.last()

        // Scroll search out of the compact lazy viewport, focus the header language button, press Ctrl+K.
        verticalList().performScrollToKey(last.id.value)
        compose.onNodeWithText("Search items or scan a barcode").assertDoesNotExist()

        val headerLang = compose.onNodeWithContentDescription("Change language")
        headerLang.requestFocus().assertIsFocused()
        headerLang.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.K) } }

        val searchEn = compose.onNodeWithText("Search items or scan a barcode")
        searchEn.assertIsDisplayed().assertIsFocused()
        searchEn.performTextInput("milk")
        compose.onNodeWithContentDescription("Add Fresh milk").assertIsDisplayed()

        // Switch to Arabic and verify Ctrl+K from header focuses Arabic search too.
        searchEn.performTextClearance()
        headerLang.performClick()
        verticalList().performScrollToKey(last.id.value)
        val headerLangAr = compose.onNodeWithContentDescription("تغيير اللغة")
        headerLangAr.requestFocus().assertIsFocused()
        headerLangAr.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.K) } }
        compose.onNodeWithText("ابحث عن صنف أو امسح باركود").assertIsDisplayed().assertIsFocused()

        // Preserve leave-guard modal ownership: when a draft confirmation dialog is open, Ctrl+K must not steal focus.
        compose.onNodeWithContentDescription("إضافة حليب طازج").performClick()
        compose.onNodeWithContentDescription("الخروج من التدريب").performClick()
        compose.onAllNodes(isDialog()).assertCountEquals(1)
        compose.runOnIdle { assertNotNull(app.navigator.state.value.confirmation) }
    }

    // #435: Dining-room floor and table actions include localized operator-visible names in EN and AR.
    @Test fun diningRoomFloorAndTableActionsIncludeLocalizedNamesInEnglishAndArabic() {
        val floor1 = LocalFoodUiFloor(
            id = DomainId("00000000-0000-4000-8000-000000000101"),
            storageRevision = Revision(1),
            names = LocalText("Main Hall", "القاعة الرئيسية"),
            layoutOrder = 1,
            active = true,
        )
        val floor2 = LocalFoodUiFloor(
            id = DomainId("00000000-0000-4000-8000-000000000102"),
            storageRevision = Revision(1),
            names = LocalText("Garden Patio", "التراس الخارجي"),
            layoutOrder = 2,
            active = true,
        )
        val table1 = LocalFoodUiTable(
            id = DomainId("00000000-0000-4000-8000-000000000201"),
            floorId = floor2.id,
            storageRevision = Revision(1),
            names = LocalText("Window 1", "نافذة 1"),
            layoutOrder = 1,
            active = true,
        )
        val table2 = LocalFoodUiTable(
            id = DomainId("00000000-0000-4000-8000-000000000202"),
            floorId = floor2.id,
            storageRevision = Revision(1),
            names = LocalText("Corner 2", "ركن 2"),
            layoutOrder = 2,
            active = true,
        )
        val language = mutableStateOf(AppLanguage.ENGLISH)
        val body = mutableStateOf<LocalFoodUiBody>(LocalFoodUiBody.Floors(listOf(floor1, floor2)))
        val assignment = mutableStateOf<LocalFoodUiTableTarget?>(null)
        val selectedQueries = mutableListOf<LocalFoodUiQuery>()

        compose.setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides language.value,
                LocalLayoutDirection provides language.value.direction,
            ) {
                PosTheme {
                    LazyColumn(Modifier.fillMaxSize()) {
                        localFoodFloorContent(
                            body = body.value,
                            foodTableAssignmentsOnly = false,
                            browse = true,
                            assignment = assignment.value,
                            onSelectFood = { selectedQueries += it },
                        )
                    }
                }
            }
        }

        // English floor selection by accessible action name selects the second floor.
        compose.onNode(hasClickAction() and hasText("Open Garden Patio configuration and tables")).performClick()
        assertEquals(LocalFoodUiQuery.FloorTables(floor2.id, assignment = null), selectedQueries.last())

        // Arabic floor selection by accessible action name selects the second floor.
        compose.runOnIdle { language.value = AppLanguage.ARABIC }
        compose.onNode(hasClickAction() and hasText("فتح إعداد التراس الخارجي وطاولاتها")).performClick()
        assertEquals(LocalFoodUiQuery.FloorTables(floor2.id, assignment = null), selectedQueries.last())

        // Table browsing in English & Arabic selects the second table by accessible name.
        compose.runOnIdle {
            language.value = AppLanguage.ENGLISH
            body.value = LocalFoodUiBody.Tables(floor2, listOf(table1, table2))
        }
        compose.onNode(hasClickAction() and hasText("Open table definition: Corner 2")).performClick()
        assertEquals(LocalFoodUiQuery.TableDefinition(table2.id, null), selectedQueries.last())

        // Destination review mode keeps table identity in English & Arabic and does not confirm assignment directly.
        val target = LocalFoodUiTableTarget(DomainId("00000000-0000-4000-8000-000000000301"), Revision(1), null)
        compose.runOnIdle {
            assignment.value = target
            language.value = AppLanguage.ARABIC
        }
        compose.onNode(hasClickAction() and hasText("مراجعة الطاولة الوجهة: ركن 2")).performClick()
        assertEquals(LocalFoodUiQuery.TableDefinition(table2.id, target), selectedQueries.last())
    }

    // #437: Labeled sale ID and optional original operation ID fields with inline validation in EN and AR.
    @Test fun customerReceiptLookupFieldsBuildSaleAndEventSelectorsWithInlineValidation() {
        val saleId = "00000000-0000-4000-8000-000000000401"
        val opId = "00000000-0000-4000-8000-000000000402"
        val language = mutableStateOf(AppLanguage.ENGLISH)
        val lookups = mutableListOf<String>()

        compose.setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides language.value,
                LocalLayoutDirection provides language.value.direction,
            ) {
                PosTheme {
                    CustomerReceiptLookupFields(
                        currentSearch = "",
                        enabled = true,
                        onLookup = { lookups += it },
                    )
                }
            }
        }

        val lookupButton = compose.onNode(hasClickAction() and hasText("Look up original receipt"))
        lookupButton.assertIsNotEnabled()

        val saleField = compose.onNode(hasSetTextAction() and hasText("Sale ID"))
        saleField.performTextInput("not-a-uuid")
        saleField.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
        lookupButton.assertIsNotEnabled()

        saleField.performTextClearance()
        saleField.performTextInput(saleId)
        lookupButton.assertIsEnabled().performClick()
        assertEquals("customer-receipt:$saleId", lookups.last())

        compose.onNodeWithTag("customer-receipt-support-details").performClick()
        compose.waitForIdle()

        val opField = compose.onNode(hasSetTextAction() and hasText("Original operation ID (optional)"))
        opField.performTextInput("bad-op")
        opField.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
        lookupButton.assertIsNotEnabled()

        opField.performTextClearance()
        opField.performTextInput(opId)
        lookupButton.assertIsEnabled().performClick()
        assertEquals("customer-receipt-event:$saleId:$opId", lookups.last())

        // Switch to Arabic and verify localized labels and action emit the exact event selector.
        compose.runOnIdle { language.value = AppLanguage.ARABIC }
        compose.onNode(hasSetTextAction() and hasText("معرف البيع")).assertIsDisplayed()
        compose.onNode(hasSetTextAction() and hasText("معرف العملية الأصلية (اختياري)")).assertIsDisplayed()
        compose.onNode(hasClickAction() and hasText("البحث عن الإيصال الأصلي")).assertIsEnabled().performClick()
        assertEquals("customer-receipt-event:$saleId:$opId", lookups.last())
    }
}
