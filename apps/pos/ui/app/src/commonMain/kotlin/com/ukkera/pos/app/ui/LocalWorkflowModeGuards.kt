package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowController
import com.ukkera.pos.app.LocalWorkspaceState
import com.ukkera.pos.app.RuntimePresentation
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.isReportsOnlyWorkspaceCompatible
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.LocalSessionWorkspaceMode
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.*

@Composable
internal fun IncompatibleWorkspaceGuardScreen(
    runtime: UkkeraRuntime,
    token: NavigationToken,
    noticeText: String,
) {
    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Notice(noticeText, caution = true, code = "POS-OPS-030", screen = "workflow.mode.guards")
        LocalSessionAccessScreen(runtime, token)
    }
}

@Composable
internal fun ReportsOnlyWorkflowScreen(
    runtime: UkkeraRuntime,
    runtimePresentation: RuntimePresentation,
    controller: LocalWorkflowController,
    state: LocalWorkspaceState,
    active: Boolean,
    token: NavigationToken,
) {
    // The same current-document controller/screen, without entering generic editors,
    // publication drafts, physical controls or unrelated pending-operation UI.
    DisposableEffect(controller, active) {
        if (active) controller.activate(LocalWorkflow.REPORTS)
        onDispose { controller.deactivate() }
    }
    if (!active) return
    if (!isReportsOnlyWorkspaceCompatible(state)) {
        IncompatibleWorkspaceGuardScreen(
            runtime = runtime,
            token = token,
            noticeText = posText(
                Res.string.pos_workflow_this_reports_only_connection_cannot_en,
                Res.string.pos_workflow_this_reports_only_connection_cannot_ar,
            ),
        )
        return
    }
    LocalBranchReportScreen(
        state,
        controller.reportDisplayCurrent(token),
        selectSection = { controller.selectBranchReportSection(it, token) },
        selectReportSale = { controller.selectReportSale(it, token) },
        selectReportPeriod = { from, through -> controller.selectReportPeriod(from, through, token) },
        restart = { controller.restartBranchReport(token) },
        next = { controller.nextBranchReportPage(token) },
        retry = { controller.retryBranchReport(token) },
        filesBound = controller.reportFilesBound(),
        export = { controller.exportBranchReport(token, it) },
        exportHistory = { controller.branchReportExportHistory(token, it) },
        recoverExport = { controller.recoverBranchReportExport(it, token) },
        cancelExport = { controller.cancelBranchReportExport(token) },
        remoteMasterClient = runtimePresentation.remoteMasterClient,
        sessionProblem = runtimePresentation.sessionProblem,
        showFoodSections = runtimePresentation.display?.uiHints?.allowedWorkflows?.contains(LocalWorkflow.FOOD) != false,
    )
}

@Composable
internal fun ReportsAreaWorkflowScreen(
    runtime: UkkeraRuntime,
    runtimePresentation: RuntimePresentation,
    controller: LocalWorkflowController,
    state: LocalWorkspaceState,
    token: NavigationToken,
) {
    if (state.workflow != LocalWorkflow.REPORTS) return
    val session = runtime.localSessionFor(token)
    val display = runtimePresentation.display
    val dashboardContext = if (session != null && display != null) {
        ManagerDashboardContext(
            branchName = display.branchName ?: display.companyName,
            companyName = display.companyName,
            actorName = display.actorName,
            allowedAreas = runtime.navigator.state.value.stacks.keys.intersect(display.allowedAreas),
            administration = session.administration,
            onNavigateArea = { targetArea ->
                runtime.navigate(NavigationAction.SelectArea(targetArea), token)
            },
            onOpenExceptions = {
                runtime.openDestination(AppRoute.OrderExceptions, token)
            },
        )
    } else {
        null
    }
    val route = runtime.navigator.state.value.activeEntry.route
    val unrestricted = display?.workspaceMode == LocalSessionWorkspaceMode.POLICY_FILTERED
    LocalBranchReportScreen(
        state,
        controller.reportDisplayCurrent(token),
        selectSection = {
            if (unrestricted && state.branchReportQuery.section != it)
                runtime.navigate(NavigationAction.Push(AppRoute.ReportSection(it)), token)
            else controller.selectBranchReportSection(it, token)
        },
        selectReportSale = { controller.selectReportSale(it, token) },
        selectReportPeriod = { from, through -> controller.selectReportPeriod(from, through, token) },
        restart = { controller.restartBranchReport(token) },
        next = { controller.nextBranchReportPage(token) },
        retry = { controller.retryBranchReport(token) },
        filesBound = controller.reportFilesBound(),
        export = { controller.exportBranchReport(token, it) },
        exportHistory = { controller.branchReportExportHistory(token, it) },
        recoverExport = { controller.recoverBranchReportExport(it, token) },
        cancelExport = { controller.cancelBranchReportExport(token) },
        // A report opened as its own destination shows only that report; Back returns to the list.
        showSections = !unrestricted || route == AppRoute.Reports,
        dashboardContext = dashboardContext.takeIf { route == AppRoute.ManagerDashboard },
        openDashboard = if (unrestricted && route == AppRoute.Reports) ({
            runtime.navigate(NavigationAction.Push(AppRoute.ManagerDashboard), token)
        }) else null,
        remoteMasterClient = runtimePresentation.remoteMasterClient,
        sessionProblem = runtimePresentation.sessionProblem,
        showFoodSections = runtimePresentation.display?.uiHints?.allowedWorkflows?.contains(LocalWorkflow.FOOD) != false,
    )
}
