package com.ukkera.pos.app

import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.training.TrainingWorkspace
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class Wave17CashReviewAndPendingTest {

    @Test
    fun dispatchUnresolvedNonPhysicalPendingAllowsOneClickSubmitAndClearWhilePhysicalAndApprovalStayBlocked() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val unresolvedCashOp = OperationId.random()
            val unresolvedPhysicalOp = OperationId.random()
            val unresolvedNotAllowedOp = OperationId.random()
            val submittedOps = mutableListOf<OperationId>()
            val ackedOps = mutableListOf<OperationId>()

            val pendingOps = mutableListOf(
                LocalPendingOperation(
                    operationId = unresolvedCashOp,
                    action = LocalAction.CASH_OPEN,
                    label = LocalText("Open cash shift", "فتح وردية نقدية"),
                    submitAllowed = true,
                    phase = LocalPendingPhase.DISPATCH_UNRESOLVED,
                ),
                LocalPendingOperation(
                    operationId = unresolvedPhysicalOp,
                    action = LocalAction.RETAIL_PAYMENT_START,
                    label = LocalText("Cash payment", "دفع نقدي"),
                    submitAllowed = true,
                    phase = LocalPendingPhase.DISPATCH_UNRESOLVED,
                ),
                LocalPendingOperation(
                    operationId = unresolvedNotAllowedOp,
                    action = LocalAction.ORDER_REPLACE,
                    label = LocalText("Order discount", "خصم طلب"),
                    submitAllowed = false,
                    phase = LocalPendingPhase.DISPATCH_UNRESOLVED,
                ),
            )

            val workflows = object : LocalWorkflowGateway by UnavailableLocalWorkflows {
                override suspend fun pending(cursor: String?): LocalPendingResult =
                    LocalPendingResult.Available(pendingOps.toList())

                override suspend fun submit(operationId: OperationId): LocalOperationResult {
                    submittedOps += operationId
                    return LocalOperationResult.Recorded(
                        operationId = operationId,
                        decision = LocalRecordedDecision.APPLIED,
                        message = LocalText("Applied", "تم التطبيق"),
                    )
                }

                override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult {
                    ackedOps += operationId
                    pendingOps.removeAll { it.operationId == operationId }
                    return LocalAcknowledgementResult.Acknowledged(operationId)
                }
            }
            val display = TrainingWorkspace.display(company = false).copy(
                allowedAreas = setOf(AppArea.CASHIER, AppArea.DRAWER, AppArea.ORDERS),
            )
            val session = object : BranchUiSession {
                override val display = display
                override val workflows = workflows
                override val lifecycle: kotlinx.coroutines.flow.StateFlow<LocalSessionLifecycle> =
                    kotlinx.coroutines.flow.MutableStateFlow(LocalSessionLifecycle.ACTIVE)
                override fun isCurrent() = true
                override suspend fun mayRestore(route: AppRoute) = true
                override fun close() = Unit
            }
            val gateway = object : BranchUiGateway {
                override val configured = true
                override suspend fun signIn(account: String, secret: CharArray) = SignInResult.Authenticated(session)
            }
            val app = UkkeraRuntime(AppDependencies(branchGateway = gateway, platform = PlatformCapabilities(PlatformFamily.DESKTOP)))
            try {
                app.openSignIn(company = false, app.navigator.token())
                app.signIn("owner", "test-pass".toCharArray(), app.navigator.token())
                app.notifyPendingChanged()
                runCurrent()

                val items = app.globalPending.value.items
                assertEquals(3, items.size)

                val cashItem = items.single { it.operationId == unresolvedCashOp }
                val physicalItem = items.single { it.operationId == unresolvedPhysicalOp }
                val notAllowedItem = items.single { it.operationId == unresolvedNotAllowedOp }

                assertTrue(cashItem.canOneClickSubmit, "DISPATCH_UNRESOLVED non-physical with submitAllowed=true must allow 1-click submit")
                assertFalse(physicalItem.canOneClickSubmit, "Physical DISPATCH_UNRESOLVED action must NEVER allow 1-click submit")
                assertTrue(physicalItem.canCheckStatus, "Physical DISPATCH_UNRESOLVED action keeps status lookup")
                assertFalse(notAllowedItem.canOneClickSubmit, "DISPATCH_UNRESOLVED with submitAllowed=false must NOT allow 1-click submit")

                // Attempting 1-click submit on physical or submitAllowed=false item is a no-op
                app.globalPendingCoordinator.submitAndClearWorkflowOp(unresolvedPhysicalOp)
                app.globalPendingCoordinator.submitAndClearWorkflowOp(unresolvedNotAllowedOp)
                runCurrent()
                assertTrue(submittedOps.isEmpty(), "Physical/non-continuable items must not be submitted")

                // 1-click submit & clear on DISPATCH_UNRESOLVED non-physical item submits, auto-acks, and clears
                app.globalPendingCoordinator.submitAndClearWorkflowOp(unresolvedCashOp)
                runCurrent()
                assertEquals(listOf(unresolvedCashOp), submittedOps)
                assertEquals(listOf(unresolvedCashOp), ackedOps)
                assertEquals(2, app.globalPending.value.totalCount)
                assertTrue(app.globalPending.value.items.none { it.operationId == unresolvedCashOp })
            } finally {
                app.close()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun workflowLiveReadCoordinatorPreservesPendingAcrossRoutineRefreshAndPreservesClosedReviewSectionOnSelection() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val pendingOp = LocalPendingOperation(
                operationId = OperationId.random(),
                action = LocalAction.CASH_OPEN,
                label = LocalText("Open cash shift", "فتح وردية نقدية"),
                submitAllowed = true,
                phase = LocalPendingPhase.STAGED,
            )
            val closedShiftId = DomainId.random()
            val closedShiftRef = LocalRecordReference(LocalRecordKind.CASH_SESSION, closedShiftId, Revision(3))
            val readQueries = mutableListOf<LocalWorkflowQuery>()
            var pendingGate: CompletableDeferred<Unit>? = null

            val workflows = object : LocalWorkflowGateway by UnavailableLocalWorkflows {
                override suspend fun pending(cursor: String?): LocalPendingResult {
                    pendingGate?.await()
                    return LocalPendingResult.Available(listOf(pendingOp))
                }

                override suspend fun read(query: LocalWorkflowQuery): LocalReadResult {
                    readQueries += query
                    return when (query.workflow) {
                        LocalWorkflow.CASH -> {
                            val records = if (query.cash?.section == LocalCashSection.CLOSED_REVIEW && query.reference == null) {
                                listOf(
                                    LocalRecord(
                                        reference = closedShiftRef,
                                        title = LocalText("Main Counter", "Main Counter"),
                                        status = LocalText("SUBMITTED_CLOSED", "SUBMITTED_CLOSED"),
                                        selectable = true,
                                    ),
                                )
                            } else {
                                emptyList()
                            }
                            LocalReadResult.Available(LocalWorkflowPage(LocalWorkflow.CASH, records, emptyList()))
                        }
                        else -> LocalReadResult.Available(LocalWorkflowPage(query.workflow, emptyList(), emptyList()))
                    }
                }
            }

            val display = TrainingWorkspace.display(company = false).copy(
                allowedAreas = setOf(AppArea.CASHIER, AppArea.DRAWER, AppArea.CATALOG),
            )
            val session = object : BranchUiSession {
                override val display = display
                override val workflows = workflows
                override val lifecycle: kotlinx.coroutines.flow.StateFlow<LocalSessionLifecycle> =
                    kotlinx.coroutines.flow.MutableStateFlow(LocalSessionLifecycle.ACTIVE)
                override fun isCurrent() = true
                override suspend fun mayRestore(route: AppRoute) = true
                override fun close() = Unit
            }
            val runtime = UkkeraRuntime(
                AppDependencies(
                    branchGateway = object : BranchUiGateway {
                        override val configured = true
                        override suspend fun signIn(account: String, secret: CharArray) = SignInResult.Authenticated(session)
                    },
                    platform = PlatformCapabilities(PlatformFamily.DESKTOP),
                ),
            )
            runtime.openSignIn(company = false, runtime.navigator.token())
            runtime.signIn("owner", "test-pass".toCharArray(), runtime.navigator.token())
            runCurrent()
            val currentToken = runtime.navigator.token()
            val controller = LocalWorkflowController(runtime, session, currentToken, this)
            try {
                controller.activate(LocalWorkflow.CASH, destination = AppRoute.Drawer)
                runCurrent()
                assertEquals(listOf(pendingOp), controller.state.value.pending)
                assertTrue(controller.state.value.pendingLoaded)

                // Suspend the next pending() read and trigger a routine refresh on the SAME workflow:
                // pending MUST stay populated and pendingLoaded MUST stay true (zero POS-OPS-038/045 flicker!).
                val gate1 = CompletableDeferred<Unit>()
                pendingGate = gate1
                controller.refresh(currentToken)
                runCurrent()
                assertEquals(
                    listOf(pendingOp),
                    controller.state.value.pending,
                    "Routine refresh on the same workflow must preserve pending items without flickering to empty",
                )
                assertTrue(
                    controller.state.value.pendingLoaded,
                    "Routine refresh on the same workflow must preserve pendingLoaded=true",
                )
                gate1.complete(Unit)
                runCurrent()

                // Suspend pending() again and trigger refreshPending(): must also preserve existing pending items.
                val gate2 = CompletableDeferred<Unit>()
                pendingGate = gate2
                controller.refreshPending(currentToken)
                runCurrent()
                assertEquals(listOf(pendingOp), controller.state.value.pending)
                assertTrue(controller.state.value.pendingLoaded)
                gate2.complete(Unit)
                runCurrent()

                // Switch to CLOSED_REVIEW section, then select a closed shift record:
                // selectRecord must preserve LocalCashSection.CLOSED_REVIEW (NOT overwrite it with OWN_SESSION!).
                pendingGate = null
                controller.selectCash(LocalCashUiQuery(LocalCashSection.CLOSED_REVIEW), currentToken)
                runCurrent()
                assertEquals(LocalCashSection.CLOSED_REVIEW, controller.state.value.cashQuery.section)
                assertEquals(1, controller.state.value.page?.records?.size)

                controller.selectRecord(closedShiftRef, currentToken)
                runCurrent()
                assertEquals(
                    LocalCashSection.CLOSED_REVIEW,
                    controller.state.value.cashQuery.section,
                    "Selecting a CASH_SESSION from CLOSED_REVIEW must stay in CLOSED_REVIEW",
                )
                val lastRead = readQueries.last()
                assertEquals(LocalCashSection.CLOSED_REVIEW, lastRead.cash?.section)
                assertEquals(closedShiftRef, lastRead.reference)

                // Switching to a DIFFERENT workflow clears pending before loading the new workflow.
                val gate3 = CompletableDeferred<Unit>()
                pendingGate = gate3
                controller.selectWorkflow(LocalWorkflow.CATALOG, currentToken)
                runCurrent()
                assertTrue(controller.state.value.pending.isEmpty(), "Switching workflow must clear prior pending state")
                assertFalse(controller.state.value.pendingLoaded)
                gate3.complete(Unit)
                runCurrent()
            } finally {
                controller.close()
                runtime.close()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
