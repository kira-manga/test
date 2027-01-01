package com.ukkera.pos.app.training

import com.ukkera.pos.app.navigation.AppArea
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrainingCurriculumAndControllerTest {

    @Test
    fun curriculumHasAllTenModulesWithAtLeastThreeStepsAndValidAnchors() {
        val modules = TrainingCurriculum.modules
        assertEquals(10, modules.size)
        assertEquals(TrainingModuleId.entries, modules.map { it.id })
        assertEquals((1..10).toList(), modules.map { it.number })

        val seenStepIds = mutableSetOf<String>()
        for (module in modules) {
            assertTrue(module.steps.size >= 3, "Module ${module.id} must have >= 3 steps")
            for (step in module.steps) {
                assertTrue(seenStepIds.add(step.id), "Duplicate step id: ${step.id}")
                for (anchor in step.allAnchorIds) {
                    assertTrue(
                        anchor in TrainingAnchorIds.all,
                        "Unknown anchor id '$anchor' in step ${step.id}",
                    )
                }
            }
        }

        // Verify the 3 required visual diagram steps exist in Modules 1, 2, and 3
        assertEquals(
            TrainingVisualKind.SINGLE_VS_MULTI_DEVICE,
            TrainingCurriculum.moduleById(TrainingModuleId.M01_GETTING_STARTED).steps.first().visualKind,
        )
        assertEquals(
            TrainingVisualKind.PAIRING_FLOW,
            TrainingCurriculum.moduleById(TrainingModuleId.M02_MULTI_DEVICE_PAIRING).steps.first().visualKind,
        )
        assertEquals(
            TrainingVisualKind.ROLE_ACCESS_MATRIX,
            TrainingCurriculum.moduleById(TrainingModuleId.M03_SIGN_IN_NAVIGATION).steps.first().visualKind,
        )
    }

    @Test
    fun singleModuleProgressionBackRestartSkipAndComplete() {
        val controller = TrainingTourController()
        val module = TrainingCurriculum.moduleById(TrainingModuleId.M06_SELLING_AND_CHECKOUT)

        controller.openHub(AppArea.CASHIER)
        assertTrue(controller.state.value.hubOpen)
        assertEquals(AppArea.CASHIER, controller.state.value.hubContextArea)

        controller.startModule(module.id, readOnly = false)
        assertFalse(controller.state.value.hubOpen)
        assertEquals(module.id, controller.state.value.activeModuleId)
        assertEquals(0, controller.state.value.stepIndex)
        assertEquals(module.steps[0], controller.activeStep)
        assertFalse(controller.state.value.canGoBack)
        assertEquals(1f / module.steps.size, controller.progressFraction)

        // Advance forward
        controller.nextStep()
        assertEquals(1, controller.state.value.stepIndex)
        assertTrue(controller.state.value.canGoBack)

        controller.nextStep()
        assertEquals(2, controller.state.value.stepIndex)

        // Go back
        controller.previousStep()
        assertEquals(1, controller.state.value.stepIndex)

        // Restart module jumps back to step 0 without marking completed
        controller.restartModule()
        assertEquals(0, controller.state.value.stepIndex)
        assertTrue(controller.state.value.completedModules.isEmpty())

        // Skip closes tour without marking completed
        controller.skipTour()
        assertNull(controller.activeStep)
        assertTrue(controller.state.value.completedModules.isEmpty())

        // Replay and complete all steps
        controller.startModule(module.id, readOnly = false)
        repeat(module.steps.size - 1) {
            assertFalse(controller.state.value.isLastStepOverall)
            controller.nextStep()
        }
        assertTrue(controller.state.value.isLastStepOverall)
        controller.nextStep()

        assertNull(controller.activeStep)
        assertTrue(module.id in controller.state.value.completedModules)
        assertEquals(0.1f, controller.progressFraction)
    }

    @Test
    fun fullWalkthroughAdvancesAcrossAllTenModulesAndSupportsCrossModuleBack() {
        val controller = TrainingTourController()
        controller.startFullWalkthrough(readOnly = true)

        assertTrue(controller.state.value.fullWalkthroughActive)
        assertEquals(TrainingModuleId.M01_GETTING_STARTED, controller.state.value.activeModuleId)
        assertEquals(0, controller.state.value.stepIndex)
        assertFalse(controller.state.value.canGoBack)

        // Advance through Module 1 into Module 2 step 0
        val m1Steps = TrainingCurriculum.moduleById(TrainingModuleId.M01_GETTING_STARTED).steps.size
        repeat(m1Steps) { controller.nextStep() }

        assertEquals(TrainingModuleId.M02_MULTI_DEVICE_PAIRING, controller.state.value.activeModuleId)
        assertEquals(0, controller.state.value.stepIndex)
        assertTrue(TrainingModuleId.M01_GETTING_STARTED in controller.state.value.completedModules)
        assertTrue(controller.state.value.canGoBack)

        // Stepping back from Module 2 step 0 returns to Module 1 last step
        controller.previousStep()
        assertEquals(TrainingModuleId.M01_GETTING_STARTED, controller.state.value.activeModuleId)
        assertEquals(m1Steps - 1, controller.state.value.stepIndex)

        // Now walk through every remaining step to finish all 10 modules
        val remainingSteps = 1 + TrainingCurriculum.modules.drop(1).sumOf { it.steps.size }
        repeat(remainingSteps - 1) {
            assertFalse(controller.state.value.isLastStepOverall)
            controller.nextStep()
        }
        assertEquals(TrainingModuleId.M10_REPORTS_ADMIN_SETTINGS, controller.state.value.activeModuleId)
        assertTrue(controller.state.value.isLastStepOverall)

        controller.nextStep()
        assertNull(controller.activeStep)
        assertFalse(controller.state.value.fullWalkthroughActive)
        assertEquals(TrainingModuleId.entries.toSet(), controller.state.value.completedModules)
        assertEquals(1f, controller.progressFraction)
    }

    @Test
    fun modulesForAreaRanksContextualModulesFirst() {
        val controller = TrainingTourController()

        val cashierRanked = controller.modulesForArea(AppArea.CASHIER)
        assertEquals(TrainingModuleId.M06_SELLING_AND_CHECKOUT, cashierRanked.first().id)
        assertEquals(10, cashierRanked.size)

        val drawerRanked = controller.modulesForArea(AppArea.DRAWER)
        assertEquals(
            listOf(TrainingModuleId.M05_CASH_DRAWER_SHIFT, TrainingModuleId.M08_CLOSE_AND_MANAGER_REVIEW),
            drawerRanked.take(2).map { it.id },
        )

        val purchasingRanked = controller.modulesForArea(AppArea.PURCHASING)
        assertEquals(TrainingModuleId.M09_PURCHASING_AND_RECEIVING, purchasingRanked.first().id)

        val ordersRanked = controller.modulesForArea(AppArea.ORDERS)
        assertEquals(TrainingModuleId.M07_ORDERS_KITCHEN_RETURNS, ordersRanked.first().id)

        val catalogRanked = controller.modulesForArea(AppArea.CATALOG)
        assertEquals(TrainingModuleId.M04_PRODUCTS_AND_STOCK, catalogRanked.first().id)

        val defaultOrder = controller.modulesForArea(null)
        assertEquals(TrainingCurriculum.modules, defaultOrder)
        assertNull(controller.recommendedModuleForArea(null))
        assertNotNull(controller.recommendedModuleForArea(AppArea.REPORTS))
    }

    @Test
    fun liveReadOnlyTourDisablesInteractiveTargetTapsWhileSandboxAutoAdvances() {
        val controller = TrainingTourController()

        // M05 step 0 is interactiveInSandbox = true with anchor SHELL_NAV_DRAWER
        controller.startModule(TrainingModuleId.M05_CASH_DRAWER_SHIFT, readOnly = true)
        assertTrue(controller.state.value.isReadOnlyLiveTour)
        assertFalse(controller.state.value.allowTargetTapForCurrentStep)

        // Interacting with anchor in live read-only mode must NOT advance
        controller.onAnchorInteracted(TrainingAnchorIds.SHELL_NAV_DRAWER)
        assertEquals(0, controller.state.value.stepIndex)

        // In Practice Sandbox mode (readOnly = false), target taps are enabled and auto-advance
        controller.startModule(TrainingModuleId.M05_CASH_DRAWER_SHIFT, readOnly = false)
        assertFalse(controller.state.value.isReadOnlyLiveTour)
        assertTrue(controller.state.value.allowTargetTapForCurrentStep)

        // Unrelated anchor is ignored
        controller.onAnchorInteracted(TrainingAnchorIds.CASHIER_SEARCH)
        assertEquals(0, controller.state.value.stepIndex)

        // Matching primary anchor advances to step 1
        controller.onAnchorInteracted(TrainingAnchorIds.SHELL_NAV_DRAWER)
        assertEquals(1, controller.state.value.stepIndex)

        // Step 1 -> step 2 via primary anchor
        controller.onAnchorInteracted(TrainingAnchorIds.DRAWER_OPEN_SHIFT)
        assertEquals(2, controller.state.value.stepIndex)

        // Step 2 is observational (interactiveInSandbox = false), so anchor tap does NOT advance
        assertFalse(controller.state.value.allowTargetTapForCurrentStep)
        controller.onAnchorInteracted(TrainingAnchorIds.DRAWER_HERO)
        assertEquals(2, controller.state.value.stepIndex)

        // Advance manually to step 3 which accepts fallback anchor DRAWER_ACTION_CASH_OUT
        controller.nextStep()
        assertEquals(3, controller.state.value.stepIndex)
        assertTrue(controller.state.value.allowTargetTapForCurrentStep)
        controller.onAnchorInteracted(TrainingAnchorIds.DRAWER_ACTION_CASH_OUT)
        assertNull(controller.activeStep)
        assertTrue(TrainingModuleId.M05_CASH_DRAWER_SHIFT in controller.state.value.completedModules)
    }

    @Test
    fun audienceFilterPreservesAllRoleModulesAlongsideRoleSpecificModules() {
        val all = TrainingCurriculum.filterByAudience(TrainingCurriculum.modules, TrainingAudience.ALL)
        assertEquals(10, all.size)

        val cashier = TrainingCurriculum.filterByAudience(TrainingCurriculum.modules, TrainingAudience.CASHIER)
        assertTrue(cashier.any { it.id == TrainingModuleId.M05_CASH_DRAWER_SHIFT })
        assertTrue(cashier.any { it.id == TrainingModuleId.M06_SELLING_AND_CHECKOUT })
        assertTrue(cashier.any { it.id == TrainingModuleId.M03_SIGN_IN_NAVIGATION })
        assertTrue(cashier.all { it.audience == TrainingAudience.CASHIER || it.audience == TrainingAudience.ALL })
    }
}
