package com.ukkera.pos.app.setup

import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GuidedPairingBusyLookupTest {

    private class RecordingController(initial: LocalSetupView) : LocalSetupController {
        val mutableState = MutableStateFlow(initial)
        override val state: StateFlow<LocalSetupView> = mutableState
        val admittedReviewIds = mutableListOf<DomainId>()
        val lookedUpReviewIds = mutableListOf<DomainId>()
        var closedAdmissions = 0

        override fun admitApprovedDevice(reviewId: DomainId) {
            admittedReviewIds += reviewId
        }

        override fun lookupDeviceAdmission(reviewId: DomainId) {
            lookedUpReviewIds += reviewId
        }

        override fun closeDeviceAdmissions() {
            closedAdmissions += 1
        }

        override fun chooseNewLocalCompany() {}
        override fun inspectOriginalCompany() {}
        override fun resumeOriginalCompany() {}
        override fun inspectOriginalInstallation() {}
        override fun prepareNewLocalCompany(input: LocalSetupNewCompanyInput) {}
        override fun completeNewLocalCompany(reviewId: DomainId, installerSecret: CharArray, headSecret: CharArray) {
            installerSecret.fill('\u0000')
            headSecret.fill('\u0000')
        }
        override fun prepareOriginalBranch(branchName: String) {}
        override fun issueOriginalBranch(reviewId: DomainId, installerSecret: CharArray) {
            installerSecret.fill('\u0000')
        }
        override fun prepareOriginalNativeTarget() {}
        override fun openOriginalFirstAccount() {}
        override fun prepareFirstAccount(input: LocalSetupFirstAccountInput) {}
        override fun installFirstAccount(reviewId: DomainId, headSecret: CharArray, employeePassword: CharArray) {
            headSecret.fill('\u0000')
            employeePassword.fill('\u0000')
        }
        override fun resumeOriginalInstallationAcknowledgement() {}
        override fun refreshOriginalStatus() {}
        override fun lockPresentation() {}
        override fun resumePresentation() {}
    }

    private fun admissionView(
        reviewId: DomainId = DomainId.random(),
        actionId: DomainId,
        requestId: DomainId,
        deviceId: DomainId,
        keyId: DomainId,
        stage: LocalSetupDeviceAdmissionStage,
        outcome: LocalSetupDeviceAdmissionOutcome? = null,
        eventId: DomainId? = null,
    ): LocalSetupView = LocalSetupView(
        phase = LocalSetupPhase.DEVICE_ADMISSION,
        deviceAdmission = LocalSetupDeviceAdmissionView(
            reviewId = reviewId,
            originalActionId = actionId,
            originalRequestId = requestId,
            deviceId = deviceId,
            keyId = keyId,
            stage = stage,
            headAttempted = true,
            admissionAttempted = stage != LocalSetupDeviceAdmissionStage.APPROVED,
            outcome = outcome,
            eventId = eventId,
        ),
    )

    @Test
    fun transientBusyAfterAdmitUsesReadOnlyLookupAndSettlesApplied() = runBlocking {
        val actionId = DomainId.random()
        val requestId = DomainId.random()
        val deviceId = DomainId.random()
        val keyId = DomainId.random()
        val approvedReviewId = DomainId.random()
        val busyReviewId = DomainId.random()
        val appliedReviewId = DomainId.random()

        val controller = RecordingController(
            admissionView(
                reviewId = approvedReviewId,
                actionId = actionId,
                requestId = requestId,
                deviceId = deviceId,
                keyId = keyId,
                stage = LocalSetupDeviceAdmissionStage.APPROVED,
            ),
        )
        val journey = PairingJourney().apply {
            openMaster()
            action = actionId
            approved = true
        }

        // 1. APPROVED dispatches admitApprovedDevice exactly once.
        journey.advance(controller, controller.state.value, busyLookupDelayMillis = 0L)
        assertEquals(listOf(approvedReviewId), controller.admittedReviewIds)
        assertEquals(emptyList(), controller.lookedUpReviewIds)

        // 2. Transient BUSY on post-commit lookup (e.g. concurrent LAN Host trust reload)
        // triggers read-only lookupDeviceAdmission and NEVER re-dispatches admitApprovedDevice.
        val busyView = admissionView(
            reviewId = busyReviewId,
            actionId = actionId,
            requestId = requestId,
            deviceId = deviceId,
            keyId = keyId,
            stage = LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED,
            outcome = LocalSetupDeviceAdmissionOutcome.BUSY,
        )
        controller.mutableState.value = busyView
        assertTrue(journey.canRetryBusyAdmissionLookup(busyView))
        journey.advance(controller, busyView, busyLookupDelayMillis = 0L)
        assertEquals(listOf(approvedReviewId), controller.admittedReviewIds)
        assertEquals(listOf(busyReviewId), controller.lookedUpReviewIds)
        assertEquals(1, journey.busyAdmissionLookups)

        // 3. Settled APPLIED transitions cleanly to closeDeviceAdmissions.
        val appliedView = admissionView(
            reviewId = appliedReviewId,
            actionId = actionId,
            requestId = requestId,
            deviceId = deviceId,
            keyId = keyId,
            stage = LocalSetupDeviceAdmissionStage.APPLIED,
            outcome = LocalSetupDeviceAdmissionOutcome.APPLIED,
            eventId = requestId,
        )
        controller.mutableState.value = appliedView
        journey.advance(controller, appliedView, busyLookupDelayMillis = 0L)
        assertTrue(journey.applied)
        assertEquals(1, controller.closedAdmissions)
        assertEquals(listOf(approvedReviewId), controller.admittedReviewIds)
    }

    @Test
    fun busyLookupStopsAtBoundAndHandsBackToRecovery() = runBlocking {
        val actionId = DomainId.random()
        val requestId = DomainId.random()
        val deviceId = DomainId.random()
        val keyId = DomainId.random()
        val controller = RecordingController(LocalSetupView())
        val journey = PairingJourney().apply {
            openMaster()
            action = actionId
            approved = true
        }

        repeat(MAX_BUSY_ADMISSION_LOOKUPS) { idx ->
            val view = admissionView(
                actionId = actionId,
                requestId = requestId,
                deviceId = deviceId,
                keyId = keyId,
                stage = LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED,
                outcome = LocalSetupDeviceAdmissionOutcome.BUSY,
            )
            controller.mutableState.value = view
            assertTrue(journey.canRetryBusyAdmissionLookup(view), "Attempt ${idx + 1} should be allowed")
            journey.advance(controller, view, busyLookupDelayMillis = 0L)
        }
        assertEquals(MAX_BUSY_ADMISSION_LOOKUPS, controller.lookedUpReviewIds.size)
        assertEquals(MAX_BUSY_ADMISSION_LOOKUPS, journey.busyAdmissionLookups)

        val exhaustedView = admissionView(
            actionId = actionId,
            requestId = requestId,
            deviceId = deviceId,
            keyId = keyId,
            stage = LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED,
            outcome = LocalSetupDeviceAdmissionOutcome.BUSY,
        )
        controller.mutableState.value = exhaustedView
        assertFalse(journey.canRetryBusyAdmissionLookup(exhaustedView))
        journey.advance(controller, exhaustedView, busyLookupDelayMillis = 0L)
        assertEquals(MAX_BUSY_ADMISSION_LOOKUPS, controller.lookedUpReviewIds.size)
        assertEquals(emptyList(), controller.admittedReviewIds)

        journey.reset()
        assertEquals(0, journey.busyAdmissionLookups)
    }

    @Test
    fun nonBusyOrUnapprovedOutcomesNeverRetryLookup() = runBlocking {
        val actionId = DomainId.random()
        val requestId = DomainId.random()
        val deviceId = DomainId.random()
        val keyId = DomainId.random()
        val controller = RecordingController(LocalSetupView())
        val journey = PairingJourney().apply {
            openMaster()
            action = actionId
            approved = true
        }

        for (outcome in listOf(
            LocalSetupDeviceAdmissionOutcome.DENIED,
            LocalSetupDeviceAdmissionOutcome.UNAVAILABLE,
            LocalSetupDeviceAdmissionOutcome.STORAGE_UNCERTAIN,
            LocalSetupDeviceAdmissionOutcome.KNOWN_NO_EFFECT,
            null,
        )) {
            val view = admissionView(
                actionId = actionId,
                requestId = requestId,
                deviceId = deviceId,
                keyId = keyId,
                stage = if (outcome == LocalSetupDeviceAdmissionOutcome.KNOWN_NO_EFFECT) {
                    LocalSetupDeviceAdmissionStage.KNOWN_NO_EFFECT
                } else {
                    LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED
                },
                outcome = outcome,
            )
            controller.mutableState.value = view
            assertFalse(journey.canRetryBusyAdmissionLookup(view))
            journey.advance(controller, view, busyLookupDelayMillis = 0L)
        }

        // Different originalActionId or unapproved state must also never retry.
        val foreignBusy = admissionView(
            actionId = DomainId.random(),
            requestId = requestId,
            deviceId = deviceId,
            keyId = keyId,
            stage = LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED,
            outcome = LocalSetupDeviceAdmissionOutcome.BUSY,
        )
        controller.mutableState.value = foreignBusy
        assertFalse(journey.canRetryBusyAdmissionLookup(foreignBusy))
        journey.advance(controller, foreignBusy, busyLookupDelayMillis = 0L)

        journey.approved = false
        val unapprovedBusy = admissionView(
            actionId = actionId,
            requestId = requestId,
            deviceId = deviceId,
            keyId = keyId,
            stage = LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED,
            outcome = LocalSetupDeviceAdmissionOutcome.BUSY,
        )
        controller.mutableState.value = unapprovedBusy
        assertFalse(journey.canRetryBusyAdmissionLookup(unapprovedBusy))
        journey.advance(controller, unapprovedBusy, busyLookupDelayMillis = 0L)

        // A reset journey, locked view, active problem, already applied, approval-stage BUSY,
        // and stale view snapshots must never schedule or dispatch a lookup.
        journey.approved = true
        val busyView = admissionView(
            actionId = actionId,
            requestId = requestId,
            deviceId = deviceId,
            keyId = keyId,
            stage = LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED,
            outcome = LocalSetupDeviceAdmissionOutcome.BUSY,
        )

        journey.reset()
        controller.mutableState.value = busyView
        assertFalse(journey.canRetryBusyAdmissionLookup(busyView))
        journey.advance(controller, busyView, busyLookupDelayMillis = 0L)
        journey.action = actionId
        journey.approved = true

        val problemBusy = busyView.copy(problem = LocalSetupProblem.BUSY)
        controller.mutableState.value = problemBusy
        assertFalse(journey.canRetryBusyAdmissionLookup(problemBusy))
        journey.advance(controller, problemBusy, busyLookupDelayMillis = 0L)

        val lockedBusy = busyView.copy(locked = true)
        controller.mutableState.value = lockedBusy
        assertFalse(journey.canRetryBusyAdmissionLookup(lockedBusy))
        journey.advance(controller, lockedBusy, busyLookupDelayMillis = 0L)

        val approvalStageBusy = admissionView(
            actionId = actionId,
            requestId = requestId,
            deviceId = deviceId,
            keyId = keyId,
            stage = LocalSetupDeviceAdmissionStage.APPROVAL_UNRESOLVED,
            outcome = LocalSetupDeviceAdmissionOutcome.BUSY,
        )
        controller.mutableState.value = approvalStageBusy
        assertFalse(journey.canRetryBusyAdmissionLookup(approvalStageBusy))
        journey.advance(controller, approvalStageBusy, busyLookupDelayMillis = 0L)

        journey.applied = true
        controller.mutableState.value = busyView
        assertFalse(journey.canRetryBusyAdmissionLookup(busyView))
        journey.advance(controller, busyView, busyLookupDelayMillis = 0L)
        journey.applied = false

        // Stale snapshot (controller.state.value moved on before dispatch) must be ignored.
        val newerBusy = admissionView(
            actionId = actionId,
            requestId = requestId,
            deviceId = deviceId,
            keyId = keyId,
            stage = LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED,
            outcome = LocalSetupDeviceAdmissionOutcome.BUSY,
        )
        controller.mutableState.value = newerBusy
        assertTrue(journey.canRetryBusyAdmissionLookup(busyView))
        journey.advance(controller, busyView, busyLookupDelayMillis = 0L)

        assertEquals(0, journey.busyAdmissionLookups)
        assertEquals(emptyList(), controller.lookedUpReviewIds)
        assertEquals(emptyList(), controller.admittedReviewIds)
    }
}
