package com.ukkera.pos.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.ukkera.pos.app.setup.PairingJourney
import com.ukkera.pos.app.setup.localizedInstalledIdentityKind
import com.ukkera.pos.app.setup.permissionLabel
import com.ukkera.pos.app.setup.setupEnumDisplayLabel
import com.ukkera.pos.app.training.TrainingCategory
import com.ukkera.pos.app.training.TrainingKitchenStage
import com.ukkera.pos.app.training.TrainingOperatingMode
import com.ukkera.pos.app.training.TrainingOrderStatus
import com.ukkera.pos.app.training.TrainingPairingStage
import com.ukkera.pos.app.training.TrainingSandboxEngine
import com.ukkera.pos.app.training.TrainingSandboxTestTags
import com.ukkera.pos.app.training.TrainingStaffRole
import com.ukkera.pos.app.training.TrainingTender
import com.ukkera.pos.app.training.TrainingWorkspace
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.CashierScreen
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.OwnerAccess
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SelfOwnedInstalledIdentityTargetKindV2
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class Wave19TrainingAndSetupTest {

    @get:Rule
    val compose = createComposeRule()

    private val rawEnumPattern = Regex("^[A-Z][A-Z0-9_]{2,}$")

    @Test
    fun trainingSandboxEngineBootsInstantlyWithPreSeededDemoStore() {
        // Warm up Compose string resource cache before timing engine instantiation.
        TrainingSandboxEngine()

        val startNanos = System.nanoTime()
        val engine = TrainingSandboxEngine()
        val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L

        val state = engine.state.value
        assertTrue(elapsedMs < 50L, "Expected TrainingSandboxEngine boot <50ms, took ${elapsedMs}ms")
        assertTrue(state.masterLaunched)
        assertEquals(TrainingOperatingMode.SOLO, state.operatingMode)
        assertTrue(state.products.size >= 12)
        assertTrue(state.orders.size >= 3)
        assertTrue(state.parkedTickets.isNotEmpty())
        assertTrue(state.suppliers.size >= 2)
        assertTrue(state.purchaseOrders.isNotEmpty())
        assertTrue(state.staff.size >= 3)
        assertEquals(1, state.pairedDevices.size)
        assertTrue(state.pairedDevices.first().isMaster)
        assertFalse(state.introDismissed)
    }

    @Test
    fun trainingSandboxSimulatesMasterLaunchPairingSoloTeamAndEndToEndWorkflows() {
        val workspace = TrainingWorkspace()
        val engine = workspace.sandbox

        // 1. Master launch + Solo/Team switch
        engine.simulateMasterLaunch("Demo Bistro")
        assertEquals("Demo Bistro", engine.state.value.storeName.en)
        engine.toggleOperatingMode()
        assertEquals(TrainingOperatingMode.TEAM, engine.state.value.operatingMode)
        engine.setOperatingMode(TrainingOperatingMode.SOLO)
        assertEquals(TrainingOperatingMode.SOLO, engine.state.value.operatingMode)

        // 2. Simulated Device Pairing (~250ms pulse -> virtual Counter Tablet #2 + 6-digit code -> 1-tap Accept)
        engine.startSimulatedPairing()
        assertEquals(TrainingPairingStage.DISCOVERING, engine.state.value.pairingStage)
        assertEquals(TrainingOperatingMode.TEAM, engine.state.value.operatingMode)
        engine.completeSimulatedDiscovery()
        assertEquals(TrainingPairingStage.AWAITING_APPROVAL, engine.state.value.pairingStage)
        val pending = assertNotNull(engine.state.value.pendingPairingDevice)
        assertEquals("Counter Tablet #2", pending.name.en)
        assertEquals("جهاز الكاشير ٢", pending.name.ar)
        assertTrue(pending.matchCode.filter { it.isDigit() }.length == 6)
        assertTrue(engine.acceptSimulatedDevice())
        assertEquals(TrainingPairingStage.CONNECTED, engine.state.value.pairingStage)
        assertEquals(2, engine.state.value.pairedDevices.size)
        assertEquals("Counter Tablet #2", engine.state.value.pairedDevices.last().name.en)

        // 3. Cart Hold/Park, Resume & Checkout (updates Orders & Drawer cash received)
        val firstProduct = engine.state.value.products.first()
        assertTrue(workspace.add(firstProduct.id))
        assertTrue(workspace.add(firstProduct.id))
        val parked = assertNotNull(engine.holdBasket(workspace.basket.value))
        workspace.clear()
        assertEquals(0, workspace.basket.value.count)

        val resumed = assertNotNull(engine.takeParkedTicket(parked.id))
        workspace.restoreLines(resumed.lines)
        assertEquals(2, workspace.basket.value.count)

        val cashBefore = engine.state.value.cashReceivedMinor
        val ordersBefore = engine.state.value.orders.size
        val receipt = assertNotNull(engine.checkout(workspace.basket.value, TrainingTender.CASH))
        workspace.clear()
        assertEquals(ordersBefore + 1, engine.state.value.orders.size)
        assertEquals(cashBefore + receipt.total.minor, engine.state.value.cashReceivedMinor)

        // 4. Kitchen Bump & Refund
        val tableOrder = engine.state.value.orders.first { it.kitchenStage == TrainingKitchenStage.WAITING }
        assertEquals(TrainingKitchenStage.PREPARING, engine.bumpKitchenOrder(tableOrder.id))
        assertEquals(TrainingKitchenStage.READY, engine.bumpKitchenOrder(tableOrder.id))
        assertTrue(engine.refundOrder(receipt.orderId))
        assertEquals(
            TrainingOrderStatus.REFUNDED,
            engine.state.value.orders.first { it.id == receipt.orderId }.status,
        )

        // 5. Drawer operations: Pop, Cash In, Cash Out, Safe Drop, Close Shift, Reopen Shift
        val eventsBefore = engine.state.value.drawerEvents.size
        engine.popDrawer()
        engine.recordCashIn(10_000L)
        engine.recordCashOut(5_000L)
        val safeBefore = engine.state.value.safeBalanceMinor
        engine.recordSafeDrop(20_000L)
        assertEquals(safeBefore + 20_000L, engine.state.value.safeBalanceMinor)
        assertTrue(engine.state.value.drawerEvents.size >= eventsBefore + 4)

        val expected = engine.state.value.expectedDrawerCashMinor
        val variance = engine.closeShift(expected + 500L)
        assertEquals(500L, variance)
        assertFalse(engine.state.value.drawerShiftOpen)
        engine.openShift(50_000L)
        assertTrue(engine.state.value.drawerShiftOpen)
        assertEquals(50_000L, engine.state.value.expectedDrawerCashMinor)

        // 6. Stock, Catalog, Purchasing & People
        assertTrue(engine.quickStockIn(firstProduct.id, 10))
        val addedProduct = assertNotNull(engine.addProduct("Iced Latte", 6500L, TrainingCategory.CAFE, 15))
        assertTrue(engine.state.value.products.any { it.id == addedProduct.id })
        val addedSupplier = assertNotNull(engine.addSupplier("Delta Dairy Co"))
        assertTrue(engine.state.value.suppliers.any { it.id == addedSupplier.id })
        val pendingPo = engine.state.value.purchaseOrders.first { !it.received }
        assertTrue(engine.receivePurchaseOrder(pendingPo.id))
        assertTrue(engine.state.value.purchaseOrders.first { it.id == pendingPo.id }.received)
        val addedStaff = assertNotNull(engine.addStaffMember("Nadia", TrainingStaffRole.CASHIER))
        assertTrue(engine.state.value.staff.any { it.id == addedStaff.id })

        // 7. 1-tap Reset Demo Data restores clean seeded state
        workspace.resetDemoData()
        assertEquals(1, engine.state.value.pairedDevices.size)
        assertEquals(TrainingOperatingMode.SOLO, engine.state.value.operatingMode)
        assertEquals(3, engine.state.value.orders.size)
        assertEquals(12, engine.state.value.products.size)
        assertEquals(200_000L, engine.state.value.safeBalanceMinor)
        assertTrue(engine.state.value.drawerShiftOpen)
        workspace.close()
    }

    @Test
    fun trainingWorkspaceDisplayContextLocalizesCleanlyInEnglishAndArabic() {
        val enBranch = TrainingWorkspace.display(company = false, language = AppLanguage.ENGLISH)
        val arBranch = TrainingWorkspace.display(company = false, language = AppLanguage.ARABIC)
        val arCompany = TrainingWorkspace.display(company = true, language = AppLanguage.ARABIC)

        assertTrue(enBranch.actorName.isNotBlank())
        assertTrue(enBranch.companyName.isNotBlank())
        assertNotNull(enBranch.branchName)

        // Arabic display context must contain Arabic script and zero hardcoded English labels.
        val arabicChar = Regex("[\u0600-\u06FF]")
        assertTrue(arabicChar.containsMatchIn(arBranch.actorName), "Expected Arabic actorName, got '${arBranch.actorName}'")
        assertTrue(arabicChar.containsMatchIn(arBranch.companyName), "Expected Arabic companyName, got '${arBranch.companyName}'")
        assertTrue(arabicChar.containsMatchIn(arBranch.branchName.orEmpty()), "Expected Arabic branchName, got '${arBranch.branchName}'")
        assertNotEquals(enBranch.actorName, arBranch.actorName)
        assertNotEquals(enBranch.companyName, arBranch.companyName)
        assertFalse(arBranch.companyName.contains("Ukkera", ignoreCase = true))
        assertFalse(arBranch.actorName.contains("Training", ignoreCase = true))
        assertEquals(null, arCompany.branchName)
    }

    @Test
    fun setupEnumPickerAndPermissionLabelProduceZeroRawUpperSnakeCaseInEnglishAndArabic() {
        val renderedEn = mutableMapOf<String, String>()
        val renderedAr = mutableMapOf<String, String>()

        compose.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ENGLISH) {
                for (action in SecurityAction.entries) {
                    renderedEn["perm:${action.name}"] = permissionLabel(action)
                    renderedEn["enumAction:${action.name}"] = setupEnumDisplayLabel(action)
                }
                for (verb in PermissionVerb.entries) {
                    renderedEn["verb:${verb.name}"] = setupEnumDisplayLabel(verb)
                }
                for (effect in GrantEffect.entries) {
                    renderedEn["effect:${effect.name}"] = setupEnumDisplayLabel(effect)
                }
                for (owner in OwnerAccess.entries) {
                    renderedEn["owner:${owner.name}"] = setupEnumDisplayLabel(owner)
                }
            }
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ARABIC) {
                for (action in SecurityAction.entries) {
                    renderedAr["perm:${action.name}"] = permissionLabel(action)
                    renderedAr["enumAction:${action.name}"] = setupEnumDisplayLabel(action)
                }
                for (verb in PermissionVerb.entries) {
                    renderedAr["verb:${verb.name}"] = setupEnumDisplayLabel(verb)
                }
                for (effect in GrantEffect.entries) {
                    renderedAr["effect:${effect.name}"] = setupEnumDisplayLabel(effect)
                }
                for (owner in OwnerAccess.entries) {
                    renderedAr["owner:${owner.name}"] = setupEnumDisplayLabel(owner)
                }
            }
        }
        compose.waitForIdle()

        assertTrue(renderedEn.isNotEmpty())
        assertTrue(renderedAr.isNotEmpty())
        for ((key, value) in renderedEn) {
            assertTrue(value.isNotBlank(), "Empty EN label for $key")
            assertFalse(rawEnumPattern.matches(value), "Raw enum leaked in EN for $key -> '$value'")
        }
        val arabicChar = Regex("[\u0600-\u06FF]")
        for ((key, value) in renderedAr) {
            assertTrue(value.isNotBlank(), "Empty AR label for $key")
            assertFalse(rawEnumPattern.matches(value), "Raw enum leaked in AR for $key -> '$value'")
            assertTrue(arabicChar.containsMatchIn(value), "Expected Arabic text for $key -> '$value'")
        }

        // Verify all installed-identity target kinds have localized labels with zero raw UPPER_SNAKE_CASE.
        for (kind in SelfOwnedInstalledIdentityTargetKindV2.entries) {
            val localized = localizedInstalledIdentityKind(kind)
            assertFalse(rawEnumPattern.matches(localized.english), "Raw enum leaked in EN for $kind")
            assertTrue(arabicChar.containsMatchIn(localized.arabic), "Expected Arabic label for $kind")
        }
    }

    @Test
    fun cashierScreenInTrainingImmediatelyShowsGuidedIntroWithAllFourActions() {
        val workspace = TrainingWorkspace()
        compose.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ENGLISH) {
                PosTheme {
                    CashierScreen(
                        training = workspace,
                        state = EntryPresentation(),
                        change = {},
                        review = {},
                    )
                }
            }
        }
        compose.waitForIdle()

        compose.onNodeWithTag(TrainingSandboxTestTags.INTRO_MODAL).assertIsDisplayed()
        compose.onNodeWithTag(TrainingSandboxTestTags.INTRO_START_TOUR).assertIsDisplayed()
        compose.onNodeWithTag(TrainingSandboxTestTags.INTRO_SIMULATE_PAIRING).assertIsDisplayed()
        compose.onNodeWithTag(TrainingSandboxTestTags.INTRO_PICK_MODULE).assertIsDisplayed()
        compose.onNodeWithTag(TrainingSandboxTestTags.INTRO_FREE_EXPLORE).assertIsDisplayed()

        // Tapping Explore Freely dismisses the intro cleanly into the interactive sandbox.
        compose.onNodeWithTag(TrainingSandboxTestTags.INTRO_FREE_EXPLORE).performClick()
        compose.waitForIdle()
        assertTrue(workspace.sandbox.state.value.introDismissed)
        workspace.close()
    }

    @Test
    fun pairingJourneyFlagsAreSnapshotObservableForImmediateDoubleTapBlocking() {
        val journey = PairingJourney()
        var observedApproved = false
        var recompositions = 0
        compose.setContent {
            recompositions++
            observedApproved = journey.approved
        }
        compose.waitForIdle()
        assertFalse(observedApproved)
        val initialRecompositions = recompositions

        compose.runOnUiThread {
            journey.approved = true
        }
        compose.waitForIdle()
        assertTrue(observedApproved)
        assertTrue(recompositions > initialRecompositions, "Expected Compose recomposition when journey.approved flips")
    }
}
