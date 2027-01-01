package com.ukkera.pos.app.training

import androidx.compose.runtime.Immutable
import com.ukkera.pos.app.navigation.AppArea
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

@Immutable
public data class TrainingTourState(
    val hubOpen: Boolean = false,
    val hubContextArea: AppArea? = null,
    val activeModuleId: TrainingModuleId? = null,
    val stepIndex: Int = 0,
    val completedModules: Set<TrainingModuleId> = emptySet(),
    val isReadOnlyLiveTour: Boolean = false,
    val fullWalkthroughActive: Boolean = false,
) {
    public val activeModule: TrainingModule?
        get() = activeModuleId?.let(TrainingCurriculum::moduleById)

    public val activeStep: TrainingStep?
        get() = activeModule?.steps?.getOrNull(stepIndex)

    public val isTourActive: Boolean
        get() = activeStep != null

    public val isLastStepInModule: Boolean
        get() = activeModule?.let { stepIndex >= it.steps.lastIndex } ?: false

    public val isLastStepOverall: Boolean
        get() = if (fullWalkthroughActive) {
            activeModuleId == TrainingCurriculum.modules.last().id && isLastStepInModule
        } else {
            isLastStepInModule
        }

    public val canGoBack: Boolean
        get() {
            val moduleId = activeModuleId ?: return false
            if (stepIndex > 0) return true
            return fullWalkthroughActive && TrainingCurriculum.previousModuleBefore(moduleId) != null
        }

    /**
     * Live-workspace tours remain strictly read-only so users never create accidental sales,
     * cash entries, or configuration edits while exploring the guide.
     */
    public val allowTargetTapForCurrentStep: Boolean
        get() {
            val step = activeStep ?: return false
            return step.interactiveInSandbox && !isReadOnlyLiveTour
        }

    /** Progress fraction (0f..1f) of the active module, or overall module completion when idle. */
    public val progressFraction: Float
        get() {
            val module = activeModule
            return if (module != null && module.steps.isNotEmpty()) {
                ((stepIndex + 1).toFloat() / module.steps.size.toFloat()).coerceIn(0f, 1f)
            } else {
                overallCompletionFraction
            }
        }

    public val overallCompletionFraction: Float
        get() {
            val total = TrainingCurriculum.modules.size.coerceAtLeast(1)
            return (completedModules.size.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        }
}

/**
 * Pure reactive state holder for the Interactive Spotlight Guided Training system.
 *
 * Manages Training Hub visibility, contextual area ranking, individual module tours,
 * full 10-module sequential walkthroughs, live read-only isolation, and sandbox interactive
 * anchor auto-advancement.
 */
public class TrainingTourController(
    initialCompletedModules: Set<TrainingModuleId> = emptySet(),
) {
    private val mutableState = MutableStateFlow(
        TrainingTourState(completedModules = initialCompletedModules),
    )

    public val state: StateFlow<TrainingTourState> = mutableState.asStateFlow()

    public val activeStep: TrainingStep?
        get() = mutableState.value.activeStep

    public val progressFraction: Float
        get() = mutableState.value.progressFraction

    public fun openHub(contextArea: AppArea? = null) {
        mutableState.update { current ->
            current.copy(
                hubOpen = true,
                hubContextArea = contextArea,
                activeModuleId = null,
                stepIndex = 0,
                fullWalkthroughActive = false,
            )
        }
    }

    public fun closeHub() {
        mutableState.update { it.copy(hubOpen = false) }
    }

    public fun startModule(moduleId: TrainingModuleId, readOnly: Boolean) {
        mutableState.update { current ->
            current.copy(
                hubOpen = false,
                activeModuleId = moduleId,
                stepIndex = 0,
                isReadOnlyLiveTour = readOnly,
                fullWalkthroughActive = false,
            )
        }
    }

    public fun startFullWalkthrough(readOnly: Boolean) {
        mutableState.update { current ->
            current.copy(
                hubOpen = false,
                activeModuleId = TrainingCurriculum.modules.first().id,
                stepIndex = 0,
                isReadOnlyLiveTour = readOnly,
                fullWalkthroughActive = true,
            )
        }
    }

    public fun nextStep() {
        mutableState.update { current ->
            val module = current.activeModule ?: return@update current
            if (current.stepIndex < module.steps.lastIndex) {
                current.copy(stepIndex = current.stepIndex + 1)
            } else {
                val updatedCompleted = current.completedModules + module.id
                val nextModule = if (current.fullWalkthroughActive) {
                    TrainingCurriculum.nextModuleAfter(module.id)
                } else {
                    null
                }
                if (nextModule != null) {
                    current.copy(
                        activeModuleId = nextModule.id,
                        stepIndex = 0,
                        completedModules = updatedCompleted,
                    )
                } else {
                    current.copy(
                        activeModuleId = null,
                        stepIndex = 0,
                        completedModules = updatedCompleted,
                        fullWalkthroughActive = false,
                    )
                }
            }
        }
    }

    public fun previousStep() {
        mutableState.update { current ->
            val module = current.activeModule ?: return@update current
            when {
                current.stepIndex > 0 -> current.copy(stepIndex = current.stepIndex - 1)
                current.fullWalkthroughActive -> {
                    val previousModule = TrainingCurriculum.previousModuleBefore(module.id)
                        ?: return@update current
                    current.copy(
                        activeModuleId = previousModule.id,
                        stepIndex = previousModule.steps.lastIndex,
                    )
                }
                else -> current
            }
        }
    }

    public fun restartModule() {
        mutableState.update { current ->
            if (current.activeModuleId == null) current else current.copy(stepIndex = 0)
        }
    }

    public fun skipTour() {
        mutableState.update { current ->
            current.copy(
                activeModuleId = null,
                stepIndex = 0,
                fullWalkthroughActive = false,
            )
        }
    }

    /**
     * Auto-advances when the user directly interacts with the spotlighted control in Practice
     * Sandbox mode. Strictly ignored in read-only live tours.
     */
    public fun onAnchorInteracted(anchorId: String) {
        val current = mutableState.value
        if (current.isReadOnlyLiveTour) return
        val step = current.activeStep ?: return
        if (!step.interactiveInSandbox) return
        if (anchorId in step.allAnchorIds) {
            nextStep()
        }
    }

    public fun modulesForArea(area: AppArea?): List<TrainingModule> =
        TrainingCurriculum.modulesForArea(area)

    public fun recommendedModuleForArea(area: AppArea?): TrainingModule? =
        TrainingCurriculum.recommendedModuleForArea(area)
}
