package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.CashShiftReadiness
import com.ukkera.pos.app.LocalAcknowledgementResult
import com.ukkera.pos.app.LocalAction
import com.ukkera.pos.app.LocalActionForm
import com.ukkera.pos.app.LocalCashSection
import com.ukkera.pos.app.LocalCashUiQuery
import com.ukkera.pos.app.LocalCommandIntent
import com.ukkera.pos.app.LocalField
import com.ukkera.pos.app.LocalFormField
import com.ukkera.pos.app.LocalOperationResult
import com.ukkera.pos.app.LocalPendingPhase
import com.ukkera.pos.app.LocalReadResult
import com.ukkera.pos.app.LocalRecord
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalRecordedDecision
import com.ukkera.pos.app.LocalReferenceChoice
import com.ukkera.pos.app.LocalScalarInput
import com.ukkera.pos.app.LocalScalarValue
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalStageResult
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowController
import com.ukkera.pos.app.LocalWorkflowGateway
import com.ukkera.pos.app.LocalWorkflowPage
import com.ukkera.pos.app.LocalWorkflowQuery
import com.ukkera.pos.app.LocalWorkspaceState
import com.ukkera.pos.app.RuntimePresentation
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.classifyCashShiftReadiness
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.peripherals.LocalPeripheralHardwareGateway
import com.ukkera.pos.app.peripherals.LocalReceiptDispatchStatus
import com.ukkera.pos.app.peripherals.LocalSaleReceiptPrinter
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.sanitizeOpeningFloatInput
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.UtcInstant
import kotlin.math.abs
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val UUID_PATTERN = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

internal fun looksLikeRawUuid(raw: String?): Boolean {
    val trimmed = raw?.trim().orEmpty()
    return trimmed.length == 36 && UUID_PATTERN.matches(trimmed)
}

internal fun sanitizeDrawerDisplayLabel(raw: String?, fallback: String): String {
    val trimmed = raw?.trim().orEmpty()
    return if (trimmed.isEmpty() || looksLikeRawUuid(trimmed)) fallback else trimmed
}

private enum class DrawerHubTab { MY_SHIFT, SHIFT_HISTORY }
private enum class DrawerCashMoveMode { CASH_IN, CASH_OUT }

private sealed interface DrawerCommandOutcome {
    data class Applied(val recorded: LocalOperationResult.Recorded) : DrawerCommandOutcome
    data class Rejected(val message: LocalText) : DrawerCommandOutcome
    data class NeedsRecovery(val problem: LocalServiceProblem?) : DrawerCommandOutcome
    data class Unavailable(val problem: LocalServiceProblem) : DrawerCommandOutcome
}

private suspend fun ackDrawerOperation(
    workflows: LocalWorkflowGateway,
    operationId: OperationId,
): LocalServiceProblem? {
    var lastProblem: LocalServiceProblem = LocalServiceProblem.UNAVAILABLE
    repeat(2) { attempt ->
        try {
            when (val ack = workflows.acknowledgeRecorded(operationId)) {
                is LocalAcknowledgementResult.Acknowledged -> return null
                is LocalAcknowledgementResult.Unresolved -> lastProblem = ack.problem
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            lastProblem = LocalServiceProblem.UNAVAILABLE
        }
        if (attempt == 0) delay(150L)
    }
    return lastProblem
}

private suspend fun executeDrawerCommand(
    workflows: LocalWorkflowGateway,
    intent: LocalCommandIntent,
): DrawerCommandOutcome {
    val staged = try {
        workflows.stage(intent)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        return DrawerCommandOutcome.Unavailable(LocalServiceProblem.UNAVAILABLE)
    }
    return when (staged) {
        is LocalStageResult.NotStaged -> DrawerCommandOutcome.Unavailable(staged.problem)
        is LocalStageResult.Uncertain -> DrawerCommandOutcome.NeedsRecovery(staged.accessProblem)
        is LocalStageResult.Staged -> {
            val opId = staged.operation.operationId
            val submitted = try {
                workflows.submit(opId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                return DrawerCommandOutcome.NeedsRecovery(LocalServiceProblem.UNAVAILABLE)
            }
            when (submitted) {
                is LocalOperationResult.Recorded -> {
                    val ackProblem = ackDrawerOperation(workflows, submitted.operationId)
                    if (ackProblem != null) {
                        DrawerCommandOutcome.NeedsRecovery(ackProblem)
                    } else if (submitted.decision == LocalRecordedDecision.APPLIED) {
                        DrawerCommandOutcome.Applied(submitted)
                    } else {
                        DrawerCommandOutcome.Rejected(submitted.message)
                    }
                }
                is LocalOperationResult.Pending -> {
                    if (submitted.operation.phase == LocalPendingPhase.RECORDED_UNACKNOWLEDGED) {
                        ackDrawerOperation(workflows, submitted.operation.operationId)
                    }
                    DrawerCommandOutcome.NeedsRecovery(null)
                }
                is LocalOperationResult.Unresolved -> DrawerCommandOutcome.NeedsRecovery(submitted.problem)
            }
        }
    }
}

private fun LocalActionForm.initialScalar(field: LocalField): LocalScalarValue? =
    fields.filterIsInstance<LocalFormField.Scalar>().firstOrNull { it.field == field }?.initialValue

private fun LocalActionForm.referenceChoices(field: LocalField): List<LocalReferenceChoice> =
    fields.filterIsInstance<LocalFormField.Scalar>().firstOrNull { it.field == field }?.references.orEmpty()

private fun LocalRecord.valueByEnglishLabel(vararg prefixes: String): LocalText? =
    values.firstOrNull { rv ->
        val label = rv.label.english.trim()
        prefixes.any { p -> label.equals(p, ignoreCase = true) || label.startsWith(p, ignoreCase = true) }
    }?.value

private fun parseMoneyMinorFromRecordText(raw: String?, currency: Currency): Long? {
    if (raw.isNullOrBlank()) return null
    val cleaned = raw.replace("\u2066", "").replace("\u2069", "").trim()
    val tokenMatch = Regex("""([+-]?\d+(?:[.,٬٫]\d+)*)""").find(cleaned) ?: return null
    val normalized = normalizeAsciiDigits(tokenMatch.groupValues[1])
        .replace("٬", "")
        .replace(",", "")
        .replace("٫", ".")
    val neg = normalized.startsWith("-")
    val unsigned = normalized.removePrefix("-").removePrefix("+")
    val minor = parseMoneyMinor(unsigned, currency) ?: return null
    return if (neg) -minor else minor
}

private data class DrawerShiftSummary(
    val record: LocalRecord,
    val statusCode: String,
    val drawerLabel: String,
    val businessDate: String?,
    val expectedRaw: String?,
    val expectedMinor: Long?,
    val openingRaw: String?,
    val cashReceivedRaw: String?,
    val countedRaw: String?,
    val varianceRaw: String?,
    val pendingTransfersCount: Int,
)

private fun extractShiftSummary(
    record: LocalRecord,
    page: LocalWorkflowPage,
    currency: Currency,
    rememberedDrawerLabel: String?,
    fallbackDrawerLabel: String,
    language: AppLanguage,
): DrawerShiftSummary {
    val rawDrawerId = record.valueByEnglishLabel("Drawer", "Drawer ID")?.english?.trim()
    val matchingDrawer = page.records.firstOrNull {
        it.reference.kind == LocalRecordKind.DRAWER &&
            (rawDrawerId == null || it.reference.id.value == rawDrawerId)
    }
    val resolvedDrawerLabel = sanitizeDrawerDisplayLabel(
        raw = matchingDrawer?.title?.let { language.text(it) } ?: rememberedDrawerLabel,
        fallback = fallbackDrawerLabel,
    )
    val businessDate = record.valueByEnglishLabel("Branch business date", "Business date", "Date")?.english
        ?.trim()?.takeUnless { it.isEmpty() || looksLikeRawUuid(it) }
    val expectedText = record.valueByEnglishLabel(
        "Expected cash",
        "Expected cash at the original cut",
        "Expected at the original closing cut",
    )?.english?.trim()?.takeUnless {
        it.contains("Hidden", ignoreCase = true) || looksLikeRawUuid(it)
    }
    val openingText = record.valueByEnglishLabel("Opening cash")?.english?.trim()
    val cashReceivedText = record.valueByEnglishLabel("Customer cash received")?.english?.trim()
    val countedText = record.valueByEnglishLabel("Counted cash")?.english?.trim()
    val varianceText = record.valueByEnglishLabel("Recorded variance", "Count minus original expected")?.english?.trim()
    val pendingTransfers = record.valueByEnglishLabel("Pending safe-transfer receipts")?.english
        ?.trim()?.toIntOrNull()
        ?: page.records.count { it.reference.kind == LocalRecordKind.TRANSFER }

    return DrawerShiftSummary(
        record = record,
        statusCode = record.status?.english?.trim()?.uppercase().orEmpty(),
        drawerLabel = resolvedDrawerLabel,
        businessDate = businessDate,
        expectedRaw = expectedText?.let { formatLocalizedMoneyText(it, language) },
        expectedMinor = parseMoneyMinorFromRecordText(expectedText, currency),
        openingRaw = openingText?.let { formatLocalizedMoneyText(it, language) },
        cashReceivedRaw = cashReceivedText?.let { formatLocalizedMoneyText(it, language) },
        countedRaw = countedText?.let { formatLocalizedMoneyText(it, language) },
        varianceRaw = varianceText?.let { formatLocalizedMoneyText(it, language) },
        pendingTransfersCount = pendingTransfers,
    )
}

/**
 * Clean, 1-click commercial Cash Drawer Hub replacing the legacy raw record dump on
 * `LocalWorkflow.CASH`. Zero raw UUIDs, zero heavy accounting jargon, crisp EN LTR & AR RTL.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalDrawerHubView(
    runtime: UkkeraRuntime,
    runtimePresentation: RuntimePresentation,
    controller: LocalWorkflowController,
    state: LocalWorkspaceState,
    token: NavigationToken,
    localBusy: Boolean,
    branchCurrency: Currency,
    hasActiveSavedOperations: Boolean,
    onOpenAdvancedForms: () -> Unit,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val scope = rememberCoroutineScope()
    val uiHints = runtimePresentation.display?.uiHints ?: com.ukkera.pos.app.LocalSessionUiHints.ALL
    val peripherals = runtime.dependencies.peripherals

    val defaultDrawerLabel = posText(
        Res.string.pos_w16_drawer_default_label_en,
        Res.string.pos_w16_drawer_default_label_ar,
    )

    var selectedTab by remember(controller) {
        mutableStateOf(
            if (state.cashQuery.section == LocalCashSection.CLOSED_REVIEW || state.cashQuery.showCounts) {
                DrawerHubTab.SHIFT_HISTORY
            } else {
                DrawerHubTab.MY_SHIFT
            },
        )
    }
    var rememberedDrawerLabel by remember(controller) { mutableStateOf<String?>(null) }
    var rememberedExpectedMinor by remember(controller) { mutableStateOf<Long?>(null) }
    var successBanner by remember(controller) { mutableStateOf<LocalText?>(null) }
    var inlineError by remember(controller) { mutableStateOf<LocalText?>(null) }
    var actionBusy by remember { mutableStateOf(false) }

    // Drawer kick state
    var drawerKickOpen by remember { mutableStateOf(false) }
    var selectedKickReason by remember { mutableStateOf(DrawerNoSaleReason.MAKING_CHANGE) }
    var kickingDrawer by remember { mutableStateOf(false) }
    var drawerKickFeedback by remember { mutableStateOf<LocalReceiptDispatchStatus?>(null) }

    // Focused 1-screen modal states
    var cashMoveMode by remember { mutableStateOf<DrawerCashMoveMode?>(null) }
    var addDrawerModalOpen by remember { mutableStateOf(false) }
    var dropSafeModalOpen by remember { mutableStateOf(false) }
    var addSafeModalOpen by remember { mutableStateOf(false) }
    var approveCloseModalOpen by remember { mutableStateOf(false) }

    val page = state.page
    val forms = page?.forms.orEmpty()
    val nonSaleForm = forms.firstOrNull { it.action == LocalAction.CASH_NON_SALE }
    val beginCloseForm = forms.firstOrNull { it.action == LocalAction.CASH_BEGIN_CLOSE }
    val cancelCloseForm = forms.firstOrNull { it.action == LocalAction.CASH_CANCEL_CLOSE }
    val recordCountForm = forms.firstOrNull { it.action == LocalAction.CASH_RECORD_COUNT }
    val submitCountedForm = forms.firstOrNull { it.action == LocalAction.CASH_SUBMIT_COUNTED }
    val deliverCountedForm = forms.firstOrNull { it.action == LocalAction.CASH_DELIVER_COUNTED }
    val dropToSafeForm = forms.firstOrNull { it.action == LocalAction.CASH_DROP_TO_SAFE }
    val drawerConfigureForm = forms.firstOrNull { it.action == LocalAction.DRAWER_CONFIGURE }
    val safeConfigureForm = forms.firstOrNull { it.action == LocalAction.SAFE_CONFIGURE }
    val reviewCloseForm = forms.firstOrNull { it.action == LocalAction.CASH_REVIEW_CLOSE }

    val activeSessionRecord = page?.records?.firstOrNull {
        it.reference.kind == LocalRecordKind.CASH_SESSION &&
            it.status?.english?.trim()?.uppercase() in setOf("OPEN", "CLOSING")
    }
    val activeShift = remember(activeSessionRecord, page, branchCurrency, rememberedDrawerLabel, defaultDrawerLabel, language) {
        if (activeSessionRecord != null) {
            extractShiftSummary(
                record = activeSessionRecord,
                page = page,
                currency = branchCurrency,
                rememberedDrawerLabel = rememberedDrawerLabel,
                fallbackDrawerLabel = defaultDrawerLabel,
                language = language,
            )
        } else {
            null
        }
    }

    LaunchedEffect(activeShift?.expectedMinor, activeShift?.statusCode) {
        if (activeShift?.expectedMinor != null) {
            rememberedExpectedMinor = activeShift.expectedMinor
        } else if (activeShift == null) {
            rememberedExpectedMinor = null
        }
    }

    val controlsEnabled = !localBusy && !actionBusy && !state.formFrozen && !hasActiveSavedOperations

    fun triggerDrawerKick(gateway: LocalPeripheralHardwareGateway, reason: DrawerNoSaleReason) {
        if (kickingDrawer) return
        val session = runtime.localSessionFor(token)
        if (session == null || !session.isCurrent()) {
            drawerKickFeedback = LocalReceiptDispatchStatus.HardwareFault(
                posLocalText(
                    Res.string.pos_workflow_active_cash_session_could_not_be_ver_en,
                    Res.string.pos_workflow_active_cash_session_could_not_be_ver_ar,
                ),
            )
            return
        }
        kickingDrawer = true
        scope.launch {
            try {
                val status = withContext(Dispatchers.Default) {
                    LocalSaleReceiptPrinter.dispatchDrawerKick(
                        gateway = gateway,
                        purpose = "Operator cash-drawer open (${reason.auditLabel})",
                    )
                }
                drawerKickFeedback = status
            } finally {
                kickingDrawer = false
            }
        }
    }

    fun onRefreshAfterMutation(message: LocalText) {
        successBanner = message
        inlineError = null
        runtime.notifyPendingChanged()
        controller.refresh(runtime.navigator.token())
    }

    fun onMutationRecovery(problem: LocalServiceProblem?) {
        if (problem == LocalServiceProblem.SESSION_ENDED) {
            runtime.localSessionFor(token)?.let { runtime.localSessionEnded(it) }
        }
        controller.refreshPending(runtime.navigator.token())
        runtime.notifyPendingChanged()
    }

    val tabs = listOf(
        PosTabItem(
            id = DrawerHubTab.MY_SHIFT.name,
            label = posText(Res.string.pos_w16_drawer_tab_my_shift_en, Res.string.pos_w16_drawer_tab_my_shift_ar),
            glyph = Glyph.WALLET,
        ),
        PosTabItem(
            id = DrawerHubTab.SHIFT_HISTORY.name,
            label = posText(Res.string.pos_w16_drawer_tab_history_en, Res.string.pos_w16_drawer_tab_history_ar),
            glyph = Glyph.CLOCK,
        ),
    )

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val compact = maxWidth < 600.dp
        val initialLoading = state.page == null && state.readProblem == null && state.working

        if (initialLoading) {
            PosSkeletonCardList(rows = 3, modifier = Modifier.widthIn(max = 960.dp).padding(20.dp))
        } else {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 960.dp)
                    .fillMaxSize()
                    .testTag("drawer-hub-list"),
                contentPadding = PaddingValues(
                    horizontal = if (compact) 14.dp else 24.dp,
                    vertical = if (compact) 12.dp else 18.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 16.dp),
            ) {
                item(key = "drawer-hub-header") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeading(
                            title = posText(
                                Res.string.pos_w16_drawer_screen_title_en,
                                Res.string.pos_w16_drawer_screen_title_ar,
                            ),
                        )
                        PosTabBar(
                            tabs = tabs,
                            selectedIndex = DrawerHubTab.entries.indexOf(selectedTab),
                            onSelect = { idx ->
                                val next = DrawerHubTab.entries.getOrElse(idx) { DrawerHubTab.MY_SHIFT }
                                selectedTab = next
                                inlineError = null
                                if (next == DrawerHubTab.MY_SHIFT &&
                                    (state.cashQuery.section != LocalCashSection.MY_CASH || state.cashQuery.showCounts)
                                ) {
                                    controller.selectCash(
                                        LocalCashUiQuery(section = LocalCashSection.MY_CASH, showCounts = false),
                                        token,
                                    )
                                }
                            },
                            modifier = Modifier.testTag("drawer-hub-tabs"),
                        )
                    }
                }

                item(key = "drawer-hub-progress") {
                    PosFixedProgressSlot(visible = state.working || actionBusy)
                }

                if (state.attachmentReviewRequired) {
                    item(key = "drawer-hub-attachment-review") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Notice(
                                posText(
                                    Res.string.pos_workflow_session_renewed_your_draft_and_origi_en,
                                    Res.string.pos_workflow_session_renewed_your_draft_and_origi_ar,
                                ),
                                caution = true,
                                code = "POS-CSH-013",
                                screen = "cash.drawer.hub",
                            )
                            PosSecondaryButton(
                                text = posText(
                                    Res.string.pos_workflow_reload_current_access_and_saved_requ_en,
                                    Res.string.pos_workflow_reload_current_access_and_saved_requ_ar,
                                ),
                                enabled = !state.working,
                                onClick = { controller.reviewAttachment(token) },
                            )
                        }
                    }
                }

                if (hasActiveSavedOperations) {
                    item(key = "drawer-hub-pending-recovery") {
                        PosCard(padding = PaddingValues(16.dp)) {
                            Notice(
                                posText(
                                    Res.string.pos_w16_drawer_pending_notice_en,
                                    Res.string.pos_w16_drawer_pending_notice_ar,
                                ),
                                caution = true,
                                code = "POS-CSH-014",
                                screen = "cash.drawer.hub",
                            )
                            PosPrimaryButton(
                                text = posText(
                                    Res.string.pos_w12_b4_open_pending_actions_en,
                                    Res.string.pos_w12_b4_open_pending_actions_ar,
                                ),
                                glyph = Glyph.PENDING,
                                onClick = { runtime.openPendingDrawer() },
                            )
                        }
                    }
                }

                state.readProblem?.let { problem ->
                    item(key = "drawer-hub-read-problem") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Notice(
                                localReadProblem(problem, runtimePresentation.remoteMasterClient),
                                caution = true,
                                code = "POS-CSH-012",
                                screen = "cash.drawer.hub",
                            )
                            OutlinedButton(
                                onClick = { controller.refresh(token) },
                                enabled = !localBusy && !state.formFrozen,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget(),
                            ) {
                                Text(posText(Res.string.pos_workflow_retry_en, Res.string.pos_workflow_retry_ar))
                            }
                        }
                    }
                }

                successBanner?.let { banner ->
                    item(key = "drawer-hub-success-banner") {
                        DismissibleSuccessBanner(
                            text = language.text(banner),
                            onDismiss = { successBanner = null },
                            modifier = Modifier.testTag("cash-quick-open-banner"),
                        )
                    }
                }

                drawerKickFeedback?.let { fb ->
                    item(key = "drawer-hub-kick-feedback") {
                        if (fb.caution) {
                            Notice(
                                language.text(fb.message),
                                caution = true,
                                code = "POS-CSH-011",
                                screen = "cash.drawer.hub",
                            )
                        } else {
                            DismissibleSuccessBanner(
                                text = language.text(fb.message),
                                onDismiss = { drawerKickFeedback = null },
                            )
                        }
                    }
                }

                inlineError?.let { err ->
                    item(key = "drawer-hub-inline-error") {
                        Notice(
                            language.text(err),
                            caution = true,
                            code = "POS-CSH-015",
                            screen = "cash.drawer.hub",
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }

                when (selectedTab) {
                    DrawerHubTab.MY_SHIFT -> {
                        if (activeShift == null) {
                            // State A: No open shift
                            item(key = "drawer-hub-state-a-open-shift") {
                                val readiness = page?.let { classifyCashShiftReadiness(it, branchCurrency) }
                                    ?: CashShiftReadiness.Unavailable
                                LocalCashQuickOpenShiftCard(
                                    runtime = runtime,
                                    token = token,
                                    readiness = readiness,
                                    branchCurrency = branchCurrency,
                                    enabled = state.canStart && controlsEnabled,
                                    onCompleted = { summary -> onRefreshAfterMutation(summary) },
                                    onPendingRecovery = { onMutationRecovery(null) },
                                    onDrawerLabelOpened = { label -> rememberedDrawerLabel = label },
                                )
                            }
                        } else if (activeShift.statusCode == "OPEN") {
                            // State B: Active Open Shift
                            item(key = "drawer-hub-state-b-hero") {
                                OpenShiftHeroCard(
                                    shift = activeShift,
                                    compact = compact,
                                )
                            }
                            item(key = "drawer-hub-state-b-actions") {
                                OpenShiftActionGrid(
                                    compact = compact,
                                    enabled = controlsEnabled,
                                    canOpenDrawer = true,
                                    canCashMove = nonSaleForm != null,
                                    canCloseShift = beginCloseForm != null,
                                    onOpenDrawer = { drawerKickOpen = true },
                                    onCashIn = { cashMoveMode = DrawerCashMoveMode.CASH_IN },
                                    onCashOut = { cashMoveMode = DrawerCashMoveMode.CASH_OUT },
                                    onCloseShift = {
                                        val form = beginCloseForm ?: return@OpenShiftActionGrid
                                        val session = runtime.localSessionFor(token) ?: return@OpenShiftActionGrid
                                        val sessionId = form.initialScalar(LocalField.SESSION_ID) ?: return@OpenShiftActionGrid
                                        val expectedRev = form.initialScalar(LocalField.EXPECTED_REVISION) ?: return@OpenShiftActionGrid
                                        val workRev = form.initialScalar(LocalField.EXPECTED_WORK_REVISION) ?: return@OpenShiftActionGrid
                                        actionBusy = true
                                        inlineError = null
                                        scope.launch {
                                            try {
                                                val intent = LocalCommandIntent(
                                                    operationId = OperationId.random(),
                                                    action = LocalAction.CASH_BEGIN_CLOSE,
                                                    formVersion = form.version,
                                                    reference = activeShift.record.reference,
                                                    values = listOf(
                                                        LocalScalarInput(LocalField.SESSION_ID, sessionId),
                                                        LocalScalarInput(LocalField.EXPECTED_REVISION, expectedRev),
                                                        LocalScalarInput(LocalField.EXPECTED_WORK_REVISION, workRev),
                                                    ),
                                                )
                                                when (val res = executeDrawerCommand(session.workflows, intent)) {
                                                    is DrawerCommandOutcome.Applied -> {
                                                        runtime.notifyPendingChanged()
                                                        controller.refresh(runtime.navigator.token())
                                                    }
                                                    is DrawerCommandOutcome.Rejected -> {
                                                        inlineError = res.message
                                                        runtime.notifyPendingChanged()
                                                    }
                                                    is DrawerCommandOutcome.NeedsRecovery -> onMutationRecovery(res.problem)
                                                    is DrawerCommandOutcome.Unavailable -> {
                                                        inlineError = localizedProblemText(res.problem)
                                                    }
                                                }
                                            } catch (cancelled: CancellationException) {
                                                throw cancelled
                                            } finally {
                                                actionBusy = false
                                            }
                                        }
                                    },
                                )
                            }
                        } else {
                            // State C: Shift Currently Closing
                            item(key = "drawer-hub-state-c-closing") {
                                val transferRecord = page?.records?.firstOrNull {
                                    it.reference.kind == LocalRecordKind.TRANSFER
                                }
                                val transferStatus = transferRecord?.status?.english?.trim()?.uppercase()
                                ClosingShiftGuidedCard(
                                    runtime = runtime,
                                    token = token,
                                    shift = activeShift,
                                    currency = branchCurrency,
                                    rememberedExpectedMinor = rememberedExpectedMinor,
                                    recordCountForm = recordCountForm,
                                    submitCountedForm = submitCountedForm,
                                    deliverCountedForm = deliverCountedForm,
                                    cancelCloseForm = cancelCloseForm,
                                    transferStatus = transferStatus,
                                    enabled = controlsEnabled,
                                    onCompleted = { msg -> onRefreshAfterMutation(msg) },
                                    onRefreshState = {
                                        runtime.notifyPendingChanged()
                                        controller.refresh(runtime.navigator.token())
                                    },
                                    onPendingRecovery = { prob -> onMutationRecovery(prob) },
                                )
                            }
                        }

                        // Collapsed Manager & Safe Tools (Bottom, Closed by Default)
                        val hasManagerOrSafeTools = drawerConfigureForm != null ||
                            safeConfigureForm != null ||
                            dropToSafeForm != null ||
                            uiHints.canViewCashSafeAndTransfers ||
                            uiHints.canViewCashClosedReview
                        if (hasManagerOrSafeTools) {
                            item(key = "drawer-hub-manager-tools") {
                                ExpandableDetailsSection(
                                    title = posText(
                                        Res.string.pos_w16_drawer_manager_tools_title_en,
                                        Res.string.pos_w16_drawer_manager_tools_title_ar,
                                    ),
                                    subtitle = posText(
                                        Res.string.pos_w16_drawer_manager_tools_sub_en,
                                        Res.string.pos_w16_drawer_manager_tools_sub_ar,
                                    ),
                                    initiallyExpanded = false,
                                    tag = "drawer-manager-tools-disclosure",
                                ) {
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        if (drawerConfigureForm != null) {
                                            PosSecondaryButton(
                                                text = posText(
                                                    Res.string.pos_w16_drawer_add_drawer_cta_en,
                                                    Res.string.pos_w16_drawer_add_drawer_cta_ar,
                                                ),
                                                glyph = Glyph.PLUS,
                                                enabled = controlsEnabled,
                                                onClick = { addDrawerModalOpen = true },
                                            )
                                        }
                                        if (activeShift?.statusCode == "OPEN" && dropToSafeForm != null) {
                                            PosSecondaryButton(
                                                text = posText(
                                                    Res.string.pos_w16_drawer_drop_safe_cta_en,
                                                    Res.string.pos_w16_drawer_drop_safe_cta_ar,
                                                ),
                                                glyph = Glyph.UPLOAD,
                                                enabled = controlsEnabled,
                                                onClick = { dropSafeModalOpen = true },
                                            )
                                        }
                                        if (safeConfigureForm != null) {
                                            PosSecondaryButton(
                                                text = posText(
                                                    Res.string.pos_w16_drawer_add_safe_cta_en,
                                                    Res.string.pos_w16_drawer_add_safe_cta_ar,
                                                ),
                                                glyph = Glyph.LOCK,
                                                enabled = controlsEnabled,
                                                onClick = { addSafeModalOpen = true },
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = onOpenAdvancedForms,
                                            enabled = !localBusy && !state.formFrozen,
                                            shape = RoundedCornerShape(tokens.radius.xl),
                                            border = BorderStroke(1.dp, tokens.border.default),
                                            modifier = Modifier.touchTarget(),
                                        ) {
                                            PosIcon(Glyph.SETTINGS, tint = tokens.text.secondary, size = 16.dp)
                                            Spacer(Modifier.size(8.dp))
                                            Text(
                                                posText(
                                                    Res.string.pos_w16_drawer_advanced_toggle_en,
                                                    Res.string.pos_w16_drawer_advanced_toggle_ar,
                                                ),
                                                color = tokens.text.secondary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    DrawerHubTab.SHIFT_HISTORY -> {
                        val historyRecords = page?.records.orEmpty().filter { rec ->
                            rec.reference.kind == LocalRecordKind.CASH_COUNT ||
                                (rec.reference.kind == LocalRecordKind.CASH_SESSION &&
                                    rec.status?.english?.trim()?.uppercase() in setOf("SUBMITTED_CLOSED", "REVIEWED"))
                        }

                        if (reviewCloseForm != null) {
                            item(key = "drawer-history-approve-cta") {
                                PosCard(padding = PaddingValues(16.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        CardHeading(
                                            title = posText(
                                                Res.string.pos_w16_drawer_approve_close_title_en,
                                                Res.string.pos_w16_drawer_approve_close_title_ar,
                                            ),
                                            subtitle = posText(
                                                Res.string.pos_w16_drawer_approve_close_sub_en,
                                                Res.string.pos_w16_drawer_approve_close_sub_ar,
                                            ),
                                            modifier = Modifier.weight(1f),
                                        )
                                        PosPrimaryButton(
                                            text = posText(
                                                Res.string.pos_w16_drawer_approve_close_cta_en,
                                                Res.string.pos_w16_drawer_approve_close_cta_ar,
                                            ),
                                            glyph = Glyph.CHECK_CIRCLE,
                                            enabled = controlsEnabled,
                                            onClick = { approveCloseModalOpen = true },
                                        )
                                    }
                                }
                            }
                        }

                        if (activeShift != null && !state.cashQuery.showCounts) {
                            item(key = "drawer-history-show-current-counts") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    PosChip(
                                        selected = false,
                                        enabled = controlsEnabled,
                                        onClick = {
                                            controller.selectCash(
                                                state.cashQuery.copy(section = LocalCashSection.MY_CASH, showCounts = true),
                                                token,
                                            )
                                        },
                                        label = posText(
                                            Res.string.pos_w16_drawer_history_show_counts_en,
                                            Res.string.pos_w16_drawer_history_show_counts_ar,
                                        ),
                                        leadingGlyph = Glyph.CLOCK,
                                    )
                                }
                            }
                        }

                        if (historyRecords.isEmpty()) {
                            item(key = "drawer-history-empty") {
                                PosEmptyState(
                                    glyph = Glyph.CLOCK,
                                    title = posText(
                                        Res.string.pos_w16_drawer_history_empty_title_en,
                                        Res.string.pos_w16_drawer_history_empty_title_ar,
                                    ),
                                    subtitle = posText(
                                        Res.string.pos_w16_drawer_history_empty_sub_en,
                                        Res.string.pos_w16_drawer_history_empty_sub_ar,
                                    ),
                                )
                            }
                        } else {
                            items(
                                historyRecords,
                                key = { "history-${it.reference.kind}-${it.reference.id.value}" },
                            ) { rec ->
                                ShiftHistoryRecordCard(
                                    record = rec,
                                    language = language,
                                )
                            }
                        }

                        if (uiHints.canViewCashClosedReview) {
                            item(key = "drawer-history-lookup") {
                                var lookupInput by remember(state.search) { mutableStateOf(state.search) }
                                ExpandableDetailsSection(
                                    title = posText(
                                        Res.string.pos_w16_drawer_history_lookup_title_en,
                                        Res.string.pos_w16_drawer_history_lookup_title_ar,
                                    ),
                                    subtitle = posText(
                                        Res.string.pos_w16_drawer_history_lookup_sub_en,
                                        Res.string.pos_w16_drawer_history_lookup_sub_ar,
                                    ),
                                    initiallyExpanded = false,
                                    tag = "drawer-history-lookup-disclosure",
                                ) {
                                    OutlinedTextField(
                                        value = lookupInput,
                                        onValueChange = { lookupInput = it },
                                        singleLine = true,
                                        enabled = controlsEnabled,
                                        shape = RoundedCornerShape(12.dp),
                                        label = {
                                            Text(
                                                posText(
                                                    Res.string.pos_w16_drawer_history_lookup_label_en,
                                                    Res.string.pos_w16_drawer_history_lookup_label_ar,
                                                ),
                                            )
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    PosPrimaryButton(
                                        text = posText(
                                            Res.string.pos_w16_drawer_history_lookup_cta_en,
                                            Res.string.pos_w16_drawer_history_lookup_cta_ar,
                                        ),
                                        glyph = Glyph.SEARCH,
                                        enabled = controlsEnabled && lookupInput.isNotBlank(),
                                        onClick = {
                                            controller.changeSearch(lookupInput.trim(), token)
                                            controller.selectCash(
                                                LocalCashUiQuery(section = LocalCashSection.CLOSED_REVIEW, showCounts = false),
                                                token,
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 1-screen modal: Open physical cash drawer (No-Sale reason chips)
    DrawerOpenReasonModal(
        visible = drawerKickOpen,
        enabled = controlsEnabled,
        busy = kickingDrawer,
        selectedReason = selectedKickReason,
        onSelectReason = { selectedKickReason = it },
        onConfirm = {
            drawerKickOpen = false
            triggerDrawerKick(peripherals, selectedKickReason)
        },
        onDismiss = { drawerKickOpen = false },
    )

    // 1-screen modal: Cash In / Cash Out
    val activeCashMoveMode = cashMoveMode
    if (activeCashMoveMode != null && nonSaleForm != null && activeShift != null) {
        DrawerCashMovementModal(
            mode = activeCashMoveMode,
            runtime = runtime,
            token = token,
            form = nonSaleForm,
            sessionRef = activeShift.record.reference,
            currency = branchCurrency,
            enabled = controlsEnabled,
            onDismiss = { cashMoveMode = null },
            onSaved = { msg ->
                cashMoveMode = null
                onRefreshAfterMutation(msg)
            },
            onPendingRecovery = { prob ->
                cashMoveMode = null
                onMutationRecovery(prob)
            },
        )
    }

    // 1-screen modal: Add Counter Drawer
    if (addDrawerModalOpen && drawerConfigureForm != null) {
        DrawerSimpleNameModal(
            title = posText(Res.string.pos_w16_drawer_add_drawer_cta_en, Res.string.pos_w16_drawer_add_drawer_cta_ar),
            fieldLabel = posText(Res.string.pos_w16_drawer_add_drawer_name_en, Res.string.pos_w16_drawer_add_drawer_name_ar),
            placeholder = posText(Res.string.pos_w16_drawer_add_drawer_placeholder_en, Res.string.pos_w16_drawer_add_drawer_placeholder_ar),
            noticeCode = "POS-CSH-018",
            enabled = controlsEnabled,
            onDismiss = { addDrawerModalOpen = false },
            onSubmit = { name ->
                val session = runtime.localSessionFor(token)
                    ?: return@DrawerSimpleNameModal DrawerCommandOutcome.Unavailable(LocalServiceProblem.SESSION_ENDED)
                executeDrawerCommand(
                    workflows = session.workflows,
                    intent = LocalCommandIntent(
                        operationId = OperationId.random(),
                        action = LocalAction.DRAWER_CONFIGURE,
                        formVersion = drawerConfigureForm.version,
                        reference = null,
                        values = listOf(
                            LocalScalarInput(LocalField.DRAWER_ID, LocalScalarValue.Identifier(DomainId.random())),
                            LocalScalarInput(LocalField.LABEL, LocalScalarValue.Text(name)),
                        ),
                    ),
                )
            },
            onSaved = {
                addDrawerModalOpen = false
                onRefreshAfterMutation(
                    posLocalText(
                        Res.string.pos_w16_drawer_add_drawer_saved_en,
                        Res.string.pos_w16_drawer_add_drawer_saved_ar,
                    ),
                )
            },
            onPendingRecovery = { prob ->
                addDrawerModalOpen = false
                onMutationRecovery(prob)
            },
        )
    }

    // 1-screen modal: Drop Cash to Safe
    if (dropSafeModalOpen && dropToSafeForm != null && activeShift != null) {
        DrawerDropToSafeModal(
            runtime = runtime,
            token = token,
            form = dropToSafeForm,
            sessionRef = activeShift.record.reference,
            currency = branchCurrency,
            enabled = controlsEnabled,
            onDismiss = { dropSafeModalOpen = false },
            onSaved = {
                dropSafeModalOpen = false
                onRefreshAfterMutation(
                    posLocalText(
                        Res.string.pos_w16_drawer_drop_safe_saved_en,
                        Res.string.pos_w16_drawer_drop_safe_saved_ar,
                    ),
                )
            },
            onPendingRecovery = { prob ->
                dropSafeModalOpen = false
                onMutationRecovery(prob)
            },
        )
    }

    // 1-screen modal: Add Safe
    if (addSafeModalOpen && safeConfigureForm != null) {
        DrawerSimpleNameModal(
            title = posText(Res.string.pos_w16_drawer_add_safe_cta_en, Res.string.pos_w16_drawer_add_safe_cta_ar),
            fieldLabel = posText(Res.string.pos_w16_drawer_add_safe_name_en, Res.string.pos_w16_drawer_add_safe_name_ar),
            placeholder = posText(Res.string.pos_w16_drawer_add_safe_placeholder_en, Res.string.pos_w16_drawer_add_safe_placeholder_ar),
            noticeCode = "POS-CSH-020",
            enabled = controlsEnabled,
            onDismiss = { addSafeModalOpen = false },
            onSubmit = { name ->
                val session = runtime.localSessionFor(token)
                    ?: return@DrawerSimpleNameModal DrawerCommandOutcome.Unavailable(LocalServiceProblem.SESSION_ENDED)
                val custodianVal = safeConfigureForm.initialScalar(LocalField.CUSTODIAN_ID)
                    ?: LocalScalarValue.Identifier(session.display.actorId)
                executeDrawerCommand(
                    workflows = session.workflows,
                    intent = LocalCommandIntent(
                        operationId = OperationId.random(),
                        action = LocalAction.SAFE_CONFIGURE,
                        formVersion = safeConfigureForm.version,
                        reference = null,
                        values = listOf(
                            LocalScalarInput(LocalField.CUSTODY_ID, LocalScalarValue.Identifier(DomainId.random())),
                            LocalScalarInput(LocalField.CUSTODIAN_ID, custodianVal),
                            LocalScalarInput(LocalField.LABEL, LocalScalarValue.Text(name)),
                        ),
                    ),
                )
            },
            onSaved = {
                addSafeModalOpen = false
                onRefreshAfterMutation(
                    posLocalText(
                        Res.string.pos_w16_drawer_add_safe_saved_en,
                        Res.string.pos_w16_drawer_add_safe_saved_ar,
                    ),
                )
            },
            onPendingRecovery = { prob ->
                addSafeModalOpen = false
                onMutationRecovery(prob)
            },
        )
    }

    // 1-screen modal: Approve Closed Shift (Manager review)
    if (approveCloseModalOpen && reviewCloseForm != null) {
        DrawerSimpleNameModal(
            title = posText(Res.string.pos_w16_drawer_approve_close_title_en, Res.string.pos_w16_drawer_approve_close_title_ar),
            fieldLabel = posText(Res.string.pos_w16_drawer_note_label_en, Res.string.pos_w16_drawer_note_label_ar),
            placeholder = posText(Res.string.pos_w16_drawer_approve_close_sub_en, Res.string.pos_w16_drawer_approve_close_sub_ar),
            noticeCode = "POS-CSH-021",
            enabled = controlsEnabled,
            onDismiss = { approveCloseModalOpen = false },
            onSubmit = { reason ->
                val session = runtime.localSessionFor(token)
                    ?: return@DrawerSimpleNameModal DrawerCommandOutcome.Unavailable(LocalServiceProblem.SESSION_ENDED)
                val sessionId = reviewCloseForm.initialScalar(LocalField.SESSION_ID)
                    ?: return@DrawerSimpleNameModal DrawerCommandOutcome.Unavailable(LocalServiceProblem.INVALID_INPUT)
                val expectedRev = reviewCloseForm.initialScalar(LocalField.EXPECTED_REVISION)
                    ?: return@DrawerSimpleNameModal DrawerCommandOutcome.Unavailable(LocalServiceProblem.INVALID_INPUT)
                val nowIso = UtcInstant(Clock.System.now()).canonicalString()
                executeDrawerCommand(
                    workflows = session.workflows,
                    intent = LocalCommandIntent(
                        operationId = OperationId.random(),
                        action = LocalAction.CASH_REVIEW_CLOSE,
                        formVersion = reviewCloseForm.version,
                        reference = null,
                        values = listOf(
                            LocalScalarInput(LocalField.SESSION_ID, sessionId),
                            LocalScalarInput(LocalField.EXPECTED_REVISION, expectedRev),
                            LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                            LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(nowIso)),
                            LocalScalarInput(LocalField.REASON, LocalScalarValue.Text(reason)),
                        ),
                    ),
                )
            },
            onSaved = {
                approveCloseModalOpen = false
                onRefreshAfterMutation(
                    posLocalText(
                        Res.string.pos_w16_drawer_approve_close_saved_en,
                        Res.string.pos_w16_drawer_approve_close_saved_ar,
                    ),
                )
            },
            onPendingRecovery = { prob ->
                approveCloseModalOpen = false
                onMutationRecovery(prob)
            },
        )
    }
}

@Composable
private fun OpenShiftHeroCard(
    shift: DrawerShiftSummary,
    compact: Boolean,
) {
    val tokens = LocalUkkeraTokens.current
    val language = LocalAppLanguage.current
    PosCard(
        padding = PaddingValues(if (compact) 18.dp else 22.dp),
        modifier = Modifier.testTag("drawer-open-shift-hero"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = tokens.status.success.surface,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, tokens.status.success.border),
                ) {
                    PosIcon(
                        glyph = Glyph.WALLET,
                        tint = tokens.status.success.main,
                        modifier = Modifier.padding(11.dp).size(22.dp),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = shift.drawerLabel,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = tokens.text.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    shift.businessDate?.let { date ->
                        Text(
                            text = "\u2066${language.digits(date)}\u2069",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.text.secondary,
                        )
                    }
                }
            }
            StatusPill(
                text = posText(
                    Res.string.pos_w16_drawer_status_open_en,
                    Res.string.pos_w16_drawer_status_open_ar,
                ),
            )
        }

        // Prominent Expected Cash display
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = tokens.surface.sunken,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, tokens.border.subtle),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = posText(
                        Res.string.pos_w16_drawer_expected_cash_label_en,
                        Res.string.pos_w16_drawer_expected_cash_label_ar,
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.text.secondary,
                )
                Text(
                    text = shift.expectedRaw ?: "—",
                    style = (if (compact) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.displaySmall)
                        .copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Bold),
                    color = tokens.text.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Clean mini-metrics strip (strictly human values, zero UUIDs/revisions).
        // On compact phone widths, show 2 spacious columns (avoiding ellipsis on currency amounts)
        // since the business date is already displayed beneath the drawer title above.
        val metrics = buildList {
            shift.openingRaw?.let {
                add(
                    posText(
                        Res.string.pos_w16_drawer_metric_opening_en,
                        Res.string.pos_w16_drawer_metric_opening_ar,
                    ) to it,
                )
            }
            shift.cashReceivedRaw?.let {
                add(
                    posText(
                        Res.string.pos_w16_drawer_metric_cash_sales_en,
                        Res.string.pos_w16_drawer_metric_cash_sales_ar,
                    ) to it,
                )
            }
            if (shift.pendingTransfersCount > 0) {
                add(
                    posText(
                        Res.string.pos_w16_drawer_metric_pending_transfers_en,
                        Res.string.pos_w16_drawer_metric_pending_transfers_ar,
                    ) to language.digits(shift.pendingTransfersCount.toString()),
                )
            } else if (!compact) {
                shift.businessDate?.let {
                    add(
                        posText(
                            Res.string.pos_w16_drawer_metric_date_en,
                            Res.string.pos_w16_drawer_metric_date_ar,
                        ) to "\u2066${language.digits(it)}\u2069",
                    )
                }
            }
        }.take(3)

        if (metrics.isNotEmpty()) {
            val cols = if (compact) 2 else minOf(metrics.size, 3)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                metrics.chunked(cols).forEach { rowMetrics ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        rowMetrics.forEach { (label, value) ->
                            Surface(
                                modifier = Modifier.weight(1f),
                                color = tokens.surface.card,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, tokens.border.subtle),
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.text.secondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = value,
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontFeatureSettings = "tnum",
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = tokens.text.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class DrawerActionTileSpec(
    val tag: String,
    val title: String,
    val subtitle: String,
    val glyph: Glyph,
    val iconBg: Color,
    val iconTint: Color,
    val borderColor: Color,
    val enabled: Boolean,
    val onClick: () -> Unit,
)

@Composable
private fun OpenShiftActionGrid(
    compact: Boolean,
    enabled: Boolean,
    canOpenDrawer: Boolean,
    canCashMove: Boolean,
    canCloseShift: Boolean,
    onOpenDrawer: () -> Unit,
    onCashIn: () -> Unit,
    onCashOut: () -> Unit,
    onCloseShift: () -> Unit,
) {
    val tokens = LocalUkkeraTokens.current
    val tiles = buildList {
        if (canOpenDrawer) {
            add(
                DrawerActionTileSpec(
                    tag = "drawer-action-open-drawer",
                    title = posText(Res.string.pos_w16_drawer_action_open_drawer_en, Res.string.pos_w16_drawer_action_open_drawer_ar),
                    subtitle = posText(Res.string.pos_w16_drawer_action_open_drawer_sub_en, Res.string.pos_w16_drawer_action_open_drawer_sub_ar),
                    glyph = Glyph.WALLET,
                    iconBg = tokens.brand.container,
                    iconTint = tokens.brand.action,
                    borderColor = tokens.border.default,
                    enabled = enabled,
                    onClick = onOpenDrawer,
                ),
            )
        }
        if (canCashMove) {
            add(
                DrawerActionTileSpec(
                    tag = "drawer-action-cash-in",
                    title = posText(Res.string.pos_w16_drawer_action_cash_in_en, Res.string.pos_w16_drawer_action_cash_in_ar),
                    subtitle = posText(Res.string.pos_w16_drawer_action_cash_in_sub_en, Res.string.pos_w16_drawer_action_cash_in_sub_ar),
                    glyph = Glyph.PLUS,
                    iconBg = tokens.status.success.surface,
                    iconTint = tokens.status.success.main,
                    borderColor = tokens.border.default,
                    enabled = enabled,
                    onClick = onCashIn,
                ),
            )
            add(
                DrawerActionTileSpec(
                    tag = "drawer-action-cash-out",
                    title = posText(Res.string.pos_w16_drawer_action_cash_out_en, Res.string.pos_w16_drawer_action_cash_out_ar),
                    subtitle = posText(Res.string.pos_w16_drawer_action_cash_out_sub_en, Res.string.pos_w16_drawer_action_cash_out_sub_ar),
                    glyph = Glyph.MINUS,
                    iconBg = tokens.status.warning.surface,
                    iconTint = tokens.status.warning.main,
                    borderColor = tokens.border.default,
                    enabled = enabled,
                    onClick = onCashOut,
                ),
            )
        }
        if (canCloseShift) {
            add(
                DrawerActionTileSpec(
                    tag = "drawer-action-close-shift",
                    title = posText(Res.string.pos_w16_drawer_action_close_shift_en, Res.string.pos_w16_drawer_action_close_shift_ar),
                    subtitle = posText(Res.string.pos_w16_drawer_action_close_shift_sub_en, Res.string.pos_w16_drawer_action_close_shift_sub_ar),
                    glyph = Glyph.LOCK,
                    iconBg = tokens.status.danger.surface,
                    iconTint = tokens.status.danger.main,
                    borderColor = tokens.border.default,
                    enabled = enabled,
                    onClick = onCloseShift,
                ),
            )
        }
    }
    if (tiles.isEmpty()) return

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = posText(Res.string.pos_w16_drawer_actions_heading_en, Res.string.pos_w16_drawer_actions_heading_ar),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = tokens.text.primary,
        )
        val columns = if (compact) 2 else minOf(tiles.size, 4)
        tiles.chunked(columns).forEach { rowTiles ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rowTiles.forEach { spec ->
                    DrawerActionTile(
                        spec = spec,
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(columns - rowTiles.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun DrawerActionTile(
    spec: DrawerActionTileSpec,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUkkeraTokens.current
    Surface(
        onClick = spec.onClick,
        enabled = spec.enabled,
        modifier = modifier
            .heightIn(min = 96.dp)
            .visibleKeyboardFocus()
            .testTag(spec.tag),
        shape = RoundedCornerShape(16.dp),
        color = if (spec.enabled) tokens.surface.card else tokens.surface.sunken,
        border = BorderStroke(1.dp, spec.borderColor),
        shadowElevation = if (spec.enabled) 1.dp else 0.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                color = if (spec.enabled) spec.iconBg else tokens.surface.disabled,
                shape = CircleShape,
            ) {
                PosIcon(
                    glyph = spec.glyph,
                    tint = if (spec.enabled) spec.iconTint else tokens.text.disabled,
                    modifier = Modifier.padding(9.dp).size(20.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = spec.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (spec.enabled) tokens.text.primary else tokens.text.disabled,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = spec.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.text.secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClosingShiftGuidedCard(
    runtime: UkkeraRuntime,
    token: NavigationToken,
    shift: DrawerShiftSummary,
    currency: Currency,
    rememberedExpectedMinor: Long?,
    recordCountForm: LocalActionForm?,
    submitCountedForm: LocalActionForm?,
    deliverCountedForm: LocalActionForm?,
    cancelCloseForm: LocalActionForm?,
    transferStatus: String?,
    enabled: Boolean,
    onCompleted: (LocalText) -> Unit,
    onRefreshState: () -> Unit,
    onPendingRecovery: (LocalServiceProblem?) -> Unit,
) {
    val tokens = LocalUkkeraTokens.current
    val language = LocalAppLanguage.current
    val scope = rememberCoroutineScope()

    val expectedMinor = shift.expectedMinor ?: rememberedExpectedMinor
    val initialCounted = remember(shift.countedRaw, currency) {
        parseMoneyMinorFromRecordText(shift.countedRaw, currency)
            ?.let { formatMoneyCanonical(it, currency) }
            ?: ""
    }
    var countedInput by remember(shift.record.reference.revision) { mutableStateOf(initialCounted) }
    var varianceNote by remember(shift.record.reference.id) { mutableStateOf("") }
    var dropToSafe by remember(shift.record.reference.id) { mutableStateOf(false) }
    var retainedInput by remember(shift.record.reference.id) { mutableStateOf(formatMoneyCanonical(0L, currency)) }
    val safeChoices = remember(deliverCountedForm) {
        deliverCountedForm?.referenceChoices(LocalField.RECEIVING_CUSTODY_ID).orEmpty()
    }
    var selectedSafeId by remember(safeChoices) { mutableStateOf(safeChoices.firstOrNull()?.reference?.id) }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<LocalText?>(null) }

    val parsedCountedMinor = parseMoneyMinor(countedInput, currency)
    val varianceMinor = if (expectedMinor != null && parsedCountedMinor != null) {
        parsedCountedMinor - expectedMinor
    } else null

    PosCard(
        padding = PaddingValues(20.dp),
        modifier = Modifier.testTag("drawer-closing-shift-card"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CardHeading(
                title = posText(Res.string.pos_w16_drawer_closing_title_en, Res.string.pos_w16_drawer_closing_title_ar),
                subtitle = posText(Res.string.pos_w16_drawer_closing_sub_en, Res.string.pos_w16_drawer_closing_sub_ar),
                modifier = Modifier.weight(1f),
            )
            StatusPill(
                text = posText(Res.string.pos_w16_drawer_status_closing_en, Res.string.pos_w16_drawer_status_closing_ar),
                caution = true,
            )
        }

        if (expectedMinor != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = tokens.surface.sunken,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, tokens.border.subtle),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = posText(
                            Res.string.pos_w16_drawer_expected_cash_label_en,
                            Res.string.pos_w16_drawer_expected_cash_label_ar,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = tokens.text.secondary,
                    )
                    Text(
                        text = formatMoneyGrouped(Money(currency, expectedMinor), language),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFeatureSettings = "tnum",
                            fontWeight = FontWeight.Bold,
                        ),
                        color = tokens.text.primary,
                    )
                }
            }
        }

        if (transferStatus == "AWAITING_RECEIPT") {
            Notice(
                posText(
                    Res.string.pos_w16_drawer_closing_awaiting_safe_en,
                    Res.string.pos_w16_drawer_closing_awaiting_safe_ar,
                ),
                info = true,
            )
            return@PosCard
        }

        if (transferStatus == "RECEIVED") {
            Notice(
                posText(
                    Res.string.pos_w16_drawer_closing_safe_received_en,
                    Res.string.pos_w16_drawer_closing_safe_received_ar,
                ),
                info = true,
            )
        }

        if (recordCountForm != null && transferStatus != "RECEIVED") {
            OutlinedTextField(
                value = countedInput,
                onValueChange = {
                    countedInput = sanitizeOpeningFloatInput(it)
                    errorMessage = null
                },
                singleLine = true,
                enabled = enabled && !busy,
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                label = {
                    Text(
                        posText(
                            Res.string.pos_w16_drawer_counted_cash_label_en,
                            Res.string.pos_w16_drawer_counted_cash_label_ar,
                            language.currencyLabel(currency),
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth().testTag("drawer-closing-counted-input"),
            )
        }

        if (varianceMinor != null) {
            val varianceBadgeText = when {
                varianceMinor == 0L -> posText(
                    Res.string.pos_w16_drawer_difference_exact_en,
                    Res.string.pos_w16_drawer_difference_exact_ar,
                )
                varianceMinor > 0L -> posText(
                    Res.string.pos_w16_drawer_difference_over_en,
                    Res.string.pos_w16_drawer_difference_over_ar,
                    formatMoneyGrouped(Money(currency, varianceMinor), language),
                )
                else -> posText(
                    Res.string.pos_w16_drawer_difference_short_en,
                    Res.string.pos_w16_drawer_difference_short_ar,
                    formatMoneyGrouped(Money(currency, abs(varianceMinor)), language),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = posText(Res.string.pos_w16_drawer_difference_label_en, Res.string.pos_w16_drawer_difference_label_ar),
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.text.secondary,
                )
                StatusPill(
                    text = varianceBadgeText,
                    caution = varianceMinor < 0L,
                    info = varianceMinor > 0L,
                )
            }
        }

        if (varianceMinor == null || varianceMinor != 0L) {
            OutlinedTextField(
                value = varianceNote,
                onValueChange = {
                    varianceNote = it
                    errorMessage = null
                },
                singleLine = false,
                maxLines = 3,
                enabled = enabled && !busy,
                shape = RoundedCornerShape(12.dp),
                label = {
                    Text(
                        posText(
                            Res.string.pos_w16_drawer_variance_note_label_en,
                            Res.string.pos_w16_drawer_variance_note_label_ar,
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (safeChoices.isNotEmpty() && transferStatus == null && (parsedCountedMinor ?: 0L) > 0L) {
            PosCheckboxRow(
                label = posText(
                    Res.string.pos_w16_drawer_drop_to_safe_toggle_en,
                    Res.string.pos_w16_drawer_drop_to_safe_toggle_ar,
                ),
                checked = dropToSafe,
                onCheckedChange = { dropToSafe = it },
                enabled = enabled && !busy,
            )
            if (dropToSafe) {
                OutlinedTextField(
                    value = retainedInput,
                    onValueChange = {
                        retainedInput = sanitizeOpeningFloatInput(it)
                        errorMessage = null
                    },
                    singleLine = true,
                    enabled = enabled && !busy,
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    label = {
                        Text(
                            posText(
                                Res.string.pos_w16_drawer_retained_float_label_en,
                                Res.string.pos_w16_drawer_retained_float_label_ar,
                                language.currencyLabel(currency),
                            ),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    safeChoices.forEach { choice ->
                        val label = sanitizeDrawerDisplayLabel(language.text(choice.label), defaultLabelForSafe())
                        PosChip(
                            selected = choice.reference.id == (selectedSafeId ?: safeChoices.first().reference.id),
                            enabled = enabled && !busy,
                            onClick = { selectedSafeId = choice.reference.id },
                            label = label,
                            leadingGlyph = Glyph.LOCK,
                        )
                    }
                }
            }
        }

        errorMessage?.let { err ->
            Notice(
                language.text(err),
                caution = true,
                code = "POS-CSH-017",
                screen = "cash.drawer.closing",
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PosPrimaryButton(
                text = posText(
                    Res.string.pos_w16_drawer_count_and_close_cta_en,
                    Res.string.pos_w16_drawer_count_and_close_cta_ar,
                ),
                glyph = Glyph.CHECK_CIRCLE,
                enabled = enabled && !busy && (recordCountForm != null || submitCountedForm != null),
                modifier = Modifier.testTag("drawer-closing-confirm-cta"),
                onClick = {
                    val session = runtime.localSessionFor(token) ?: return@PosPrimaryButton
                    val countedMinor = if (transferStatus == "RECEIVED") {
                        parseMoneyMinorFromRecordText(shift.countedRaw, currency) ?: 0L
                    } else {
                        parseMoneyMinor(countedInput, currency)
                    }
                    if (countedMinor == null || countedMinor < 0L) {
                        errorMessage = posLocalText(
                            Res.string.pos_w16_drawer_invalid_non_negative_en,
                            Res.string.pos_w16_drawer_invalid_non_negative_ar,
                        )
                        return@PosPrimaryButton
                    }
                    if (varianceMinor != null && varianceMinor != 0L && varianceNote.isBlank()) {
                        errorMessage = posLocalText(
                            Res.string.pos_w16_drawer_variance_note_required_en,
                            Res.string.pos_w16_drawer_variance_note_required_ar,
                        )
                        return@PosPrimaryButton
                    }
                    val validatedRetainedMinor = if (dropToSafe && transferStatus != "RECEIVED") {
                        val parsed = parseMoneyMinor(retainedInput, currency)
                        if (parsed == null || parsed < 0L || parsed >= countedMinor) {
                            errorMessage = posLocalText(
                                Res.string.pos_w16_drawer_invalid_retained_float_en,
                                Res.string.pos_w16_drawer_invalid_retained_float_ar,
                            )
                            return@PosPrimaryButton
                        }
                        parsed
                    } else {
                        null
                    }
                    busy = true
                    errorMessage = null
                    scope.launch {
                        var countCommitted = false
                        var completed = false
                        try {
                            var latestForms = listOfNotNull(recordCountForm, submitCountedForm, deliverCountedForm)
                            val existingCountMinor = parseMoneyMinorFromRecordText(shift.countedRaw, currency)
                            if (transferStatus != "RECEIVED" &&
                                recordCountForm != null &&
                                (submitCountedForm == null || existingCountMinor != countedMinor)
                            ) {
                                val sessId = recordCountForm.initialScalar(LocalField.SESSION_ID)
                                val expRev = recordCountForm.initialScalar(LocalField.EXPECTED_REVISION)
                                if (sessId == null || expRev == null) {
                                    errorMessage = localizedProblemText(LocalServiceProblem.INVALID_INPUT)
                                    return@launch
                                }
                                val prevCount = recordCountForm.initialScalar(LocalField.PREVIOUS_CASH_COUNT_ID)
                                val nowIso = UtcInstant(Clock.System.now()).canonicalString()
                                val countValues = buildList {
                                    add(LocalScalarInput(LocalField.SESSION_ID, sessId))
                                    add(LocalScalarInput(LocalField.EXPECTED_REVISION, expRev))
                                    if (prevCount != null) add(LocalScalarInput(LocalField.PREVIOUS_CASH_COUNT_ID, prevCount))
                                    add(LocalScalarInput(LocalField.COUNTED_CASH, LocalScalarValue.Decimal(formatMoneyCanonical(countedMinor, currency))))
                                    add(LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())))
                                    add(LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(nowIso)))
                                    if (varianceNote.isNotBlank()) {
                                        add(LocalScalarInput(LocalField.REASON, LocalScalarValue.Text(varianceNote.trim())))
                                    }
                                }
                                when (
                                    val countOutcome = executeDrawerCommand(
                                        workflows = session.workflows,
                                        intent = LocalCommandIntent(
                                            operationId = OperationId.random(),
                                            action = LocalAction.CASH_RECORD_COUNT,
                                            formVersion = recordCountForm.version,
                                            reference = shift.record.reference,
                                            values = countValues,
                                        ),
                                    )
                                ) {
                                    is DrawerCommandOutcome.Applied -> {
                                        countCommitted = true
                                    }
                                    is DrawerCommandOutcome.Rejected -> {
                                        errorMessage = countOutcome.message
                                        runtime.notifyPendingChanged()
                                        return@launch
                                    }
                                    is DrawerCommandOutcome.NeedsRecovery -> {
                                        onPendingRecovery(countOutcome.problem)
                                        return@launch
                                    }
                                    is DrawerCommandOutcome.Unavailable -> {
                                        errorMessage = localizedProblemText(countOutcome.problem)
                                        return@launch
                                    }
                                }
                                val refreshed = session.workflows.read(
                                    LocalWorkflowQuery(
                                        workflow = LocalWorkflow.CASH,
                                        cash = LocalCashUiQuery(section = LocalCashSection.MY_CASH, closeToSafe = dropToSafe),
                                    ),
                                )
                                latestForms = (refreshed as? LocalReadResult.Available)?.page?.forms.orEmpty()
                            }

                            val deliverForm = latestForms.firstOrNull { it.action == LocalAction.CASH_DELIVER_COUNTED }
                            val submitForm = latestForms.firstOrNull { it.action == LocalAction.CASH_SUBMIT_COUNTED }

                            if (dropToSafe && deliverForm != null && validatedRetainedMinor != null) {
                                val choices = deliverForm.referenceChoices(LocalField.RECEIVING_CUSTODY_ID)
                                val chosenSafe = choices.firstOrNull { it.reference.id == selectedSafeId } ?: choices.firstOrNull()
                                val sessId = deliverForm.initialScalar(LocalField.SESSION_ID)
                                val expRev = deliverForm.initialScalar(LocalField.EXPECTED_REVISION)
                                val countId = deliverForm.initialScalar(LocalField.CASH_COUNT_ID)
                                val countedVal = deliverForm.initialScalar(LocalField.COUNTED_CASH)
                                if (chosenSafe != null && sessId != null && expRev != null && countId != null && countedVal != null) {
                                    val nowIso = UtcInstant(Clock.System.now()).canonicalString()
                                    when (
                                        val deliverOutcome = executeDrawerCommand(
                                            workflows = session.workflows,
                                            intent = LocalCommandIntent(
                                                operationId = OperationId.random(),
                                                action = LocalAction.CASH_DELIVER_COUNTED,
                                                formVersion = deliverForm.version,
                                                reference = shift.record.reference,
                                                values = listOf(
                                                    LocalScalarInput(LocalField.SESSION_ID, sessId),
                                                    LocalScalarInput(LocalField.EXPECTED_REVISION, expRev),
                                                    LocalScalarInput(LocalField.CASH_COUNT_ID, countId),
                                                    LocalScalarInput(LocalField.COUNTED_CASH, countedVal),
                                                    LocalScalarInput(LocalField.RETAINED_FLOAT, LocalScalarValue.Decimal(formatMoneyCanonical(validatedRetainedMinor, currency))),
                                                    LocalScalarInput(LocalField.TRANSFER_ID, LocalScalarValue.Identifier(DomainId.random())),
                                                    LocalScalarInput(LocalField.RECEIVING_CUSTODY_ID, LocalScalarValue.Reference(chosenSafe.reference)),
                                                    LocalScalarInput(LocalField.DELIVERY_EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                                                    LocalScalarInput(LocalField.DELIVERY_OCCURRED_AT, LocalScalarValue.Text(nowIso)),
                                                ),
                                            ),
                                        )
                                    ) {
                                        is DrawerCommandOutcome.Applied -> {
                                            completed = true
                                            onCompleted(
                                                posLocalText(
                                                    Res.string.pos_w16_drawer_drop_safe_saved_en,
                                                    Res.string.pos_w16_drawer_drop_safe_saved_ar,
                                                ),
                                            )
                                        }
                                        is DrawerCommandOutcome.Rejected -> {
                                            errorMessage = deliverOutcome.message
                                            runtime.notifyPendingChanged()
                                        }
                                        is DrawerCommandOutcome.NeedsRecovery -> onPendingRecovery(deliverOutcome.problem)
                                        is DrawerCommandOutcome.Unavailable -> {
                                            errorMessage = localizedProblemText(deliverOutcome.problem)
                                        }
                                    }
                                    return@launch
                                }
                            }

                            if (submitForm != null) {
                                val varianceRequired = submitForm.fields
                                    .filterIsInstance<LocalFormField.Scalar>()
                                    .firstOrNull { it.field == LocalField.VARIANCE_REASON }
                                    ?.required == true
                                if (varianceRequired && varianceNote.isBlank()) {
                                    errorMessage = posLocalText(
                                        Res.string.pos_w16_drawer_variance_note_required_en,
                                        Res.string.pos_w16_drawer_variance_note_required_ar,
                                    )
                                    return@launch
                                }
                                val sessId = submitForm.initialScalar(LocalField.SESSION_ID)
                                val expRev = submitForm.initialScalar(LocalField.EXPECTED_REVISION)
                                val countId = submitForm.initialScalar(LocalField.CASH_COUNT_ID)
                                val countedVal = submitForm.initialScalar(LocalField.COUNTED_CASH)
                                val retainedVal = submitForm.initialScalar(LocalField.RETAINED_FLOAT)
                                if (sessId == null || expRev == null || countId == null || countedVal == null || retainedVal == null) {
                                    errorMessage = localizedProblemText(LocalServiceProblem.INVALID_INPUT)
                                    return@launch
                                }
                                val transferRev = submitForm.initialScalar(LocalField.EXPECTED_TRANSFER_REVISION)
                                val submitValues = buildList {
                                    add(LocalScalarInput(LocalField.SESSION_ID, sessId))
                                    add(LocalScalarInput(LocalField.EXPECTED_REVISION, expRev))
                                    add(LocalScalarInput(LocalField.CASH_COUNT_ID, countId))
                                    add(LocalScalarInput(LocalField.COUNTED_CASH, countedVal))
                                    add(LocalScalarInput(LocalField.RETAINED_FLOAT, retainedVal))
                                    if (transferRev != null) add(LocalScalarInput(LocalField.EXPECTED_TRANSFER_REVISION, transferRev))
                                    if (varianceNote.isNotBlank()) {
                                        add(LocalScalarInput(LocalField.VARIANCE_REASON, LocalScalarValue.Text(varianceNote.trim())))
                                    }
                                }
                                when (
                                    val submitOutcome = executeDrawerCommand(
                                        workflows = session.workflows,
                                        intent = LocalCommandIntent(
                                            operationId = OperationId.random(),
                                            action = LocalAction.CASH_SUBMIT_COUNTED,
                                            formVersion = submitForm.version,
                                            reference = shift.record.reference,
                                            values = submitValues,
                                        ),
                                    )
                                ) {
                                    is DrawerCommandOutcome.Applied -> {
                                        completed = true
                                        onCompleted(
                                            posLocalText(
                                                Res.string.pos_w16_drawer_shift_closed_success_en,
                                                Res.string.pos_w16_drawer_shift_closed_success_ar,
                                            ),
                                        )
                                    }
                                    is DrawerCommandOutcome.Rejected -> {
                                        errorMessage = submitOutcome.message
                                        runtime.notifyPendingChanged()
                                    }
                                    is DrawerCommandOutcome.NeedsRecovery -> onPendingRecovery(submitOutcome.problem)
                                    is DrawerCommandOutcome.Unavailable -> {
                                        errorMessage = localizedProblemText(submitOutcome.problem)
                                    }
                                }
                            } else {
                                errorMessage = posLocalText(
                                    Res.string.pos_w16_drawer_begin_close_failed_en,
                                    Res.string.pos_w16_drawer_begin_close_failed_ar,
                                )
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } finally {
                            if (countCommitted && !completed) {
                                onRefreshState()
                            }
                            busy = false
                        }
                    }
                },
            )

            if (cancelCloseForm != null) {
                PosSecondaryButton(
                    text = posText(
                        Res.string.pos_w16_drawer_cancel_closing_cta_en,
                        Res.string.pos_w16_drawer_cancel_closing_cta_ar,
                    ),
                    enabled = enabled && !busy,
                    modifier = Modifier.testTag("drawer-closing-cancel-cta"),
                    onClick = {
                        val session = runtime.localSessionFor(token) ?: return@PosSecondaryButton
                        val sessId = cancelCloseForm.initialScalar(LocalField.SESSION_ID) ?: return@PosSecondaryButton
                        val expRev = cancelCloseForm.initialScalar(LocalField.EXPECTED_REVISION) ?: return@PosSecondaryButton
                        busy = true
                        errorMessage = null
                        scope.launch {
                            try {
                                when (
                                    val res = executeDrawerCommand(
                                        workflows = session.workflows,
                                        intent = LocalCommandIntent(
                                            operationId = OperationId.random(),
                                            action = LocalAction.CASH_CANCEL_CLOSE,
                                            formVersion = cancelCloseForm.version,
                                            reference = shift.record.reference,
                                            values = listOf(
                                                LocalScalarInput(LocalField.SESSION_ID, sessId),
                                                LocalScalarInput(LocalField.EXPECTED_REVISION, expRev),
                                            ),
                                        ),
                                    )
                                ) {
                                    is DrawerCommandOutcome.Applied -> {
                                        onCompleted(
                                            posLocalText(
                                                Res.string.pos_w16_drawer_closing_resumed_en,
                                                Res.string.pos_w16_drawer_closing_resumed_ar,
                                            ),
                                        )
                                    }
                                    is DrawerCommandOutcome.Rejected -> {
                                        errorMessage = res.message
                                        runtime.notifyPendingChanged()
                                    }
                                    is DrawerCommandOutcome.NeedsRecovery -> onPendingRecovery(res.problem)
                                    is DrawerCommandOutcome.Unavailable -> {
                                        errorMessage = localizedProblemText(res.problem)
                                    }
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } finally {
                                busy = false
                            }
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun defaultLabelForSafe(): String = posText(
    Res.string.pos_w16_drawer_select_safe_en,
    Res.string.pos_w16_drawer_select_safe_ar,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DrawerCashMovementModal(
    mode: DrawerCashMoveMode,
    runtime: UkkeraRuntime,
    token: NavigationToken,
    form: LocalActionForm,
    sessionRef: com.ukkera.pos.app.LocalRecordReference,
    currency: Currency,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onSaved: (LocalText) -> Unit,
    onPendingRecovery: (LocalServiceProblem?) -> Unit,
) {
    val language = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    val isCashIn = mode == DrawerCashMoveMode.CASH_IN

    var amountInput by remember(mode) { mutableStateOf("") }
    var noteInput by remember(mode) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<LocalText?>(null) }

    val presets = if (isCashIn) {
        listOf(
            posText(Res.string.pos_w16_drawer_preset_change_en, Res.string.pos_w16_drawer_preset_change_ar),
            posText(Res.string.pos_w16_drawer_preset_float_en, Res.string.pos_w16_drawer_preset_float_ar),
        )
    } else {
        listOf(
            posText(Res.string.pos_w16_drawer_preset_supplies_en, Res.string.pos_w16_drawer_preset_supplies_ar),
            posText(Res.string.pos_w16_drawer_preset_delivery_en, Res.string.pos_w16_drawer_preset_delivery_ar),
        )
    }

    PosModalSheet(
        visible = true,
        onDismissRequest = { if (!busy) onDismiss() },
        title = if (isCashIn) {
            posText(Res.string.pos_w16_drawer_cash_in_title_en, Res.string.pos_w16_drawer_cash_in_title_ar)
        } else {
            posText(Res.string.pos_w16_drawer_cash_out_title_en, Res.string.pos_w16_drawer_cash_out_title_ar)
        },
        subtitle = if (isCashIn) {
            posText(Res.string.pos_w16_drawer_cash_in_sub_en, Res.string.pos_w16_drawer_cash_in_sub_ar)
        } else {
            posText(Res.string.pos_w16_drawer_cash_out_sub_en, Res.string.pos_w16_drawer_cash_out_sub_ar)
        },
        maxDialogWidth = 500.dp,
        footer = {
            TextButton(
                onClick = onDismiss,
                enabled = !busy,
                modifier = Modifier.touchTarget(),
            ) {
                Text(posText(Res.string.pos_w16_drawer_cancel_en, Res.string.pos_w16_drawer_cancel_ar), color = Muted)
            }
            PosPrimaryButton(
                text = if (isCashIn) {
                    posText(Res.string.pos_w16_drawer_save_cash_in_en, Res.string.pos_w16_drawer_save_cash_in_ar)
                } else {
                    posText(Res.string.pos_w16_drawer_save_cash_out_en, Res.string.pos_w16_drawer_save_cash_out_ar)
                },
                glyph = if (isCashIn) Glyph.PLUS else Glyph.MINUS,
                enabled = enabled && !busy,
                modifier = Modifier.testTag("drawer-cash-move-save-cta"),
                onClick = {
                    val session = runtime.localSessionFor(token) ?: return@PosPrimaryButton
                    val minor = parseMoneyMinor(amountInput, currency)
                    if (minor == null || minor <= 0L) {
                        errorMessage = posLocalText(
                            Res.string.pos_w16_drawer_invalid_amount_en,
                            Res.string.pos_w16_drawer_invalid_amount_ar,
                        )
                        return@PosPrimaryButton
                    }
                    val trimmedNote = noteInput.trim()
                    if (trimmedNote.isEmpty()) {
                        errorMessage = posLocalText(
                            Res.string.pos_w16_drawer_note_required_en,
                            Res.string.pos_w16_drawer_note_required_ar,
                        )
                        return@PosPrimaryButton
                    }
                    val sessId = form.initialScalar(LocalField.SESSION_ID) ?: return@PosPrimaryButton
                    val expRev = form.initialScalar(LocalField.EXPECTED_REVISION) ?: return@PosPrimaryButton
                    busy = true
                    errorMessage = null
                    scope.launch {
                        try {
                            val nowIso = UtcInstant(Clock.System.now()).canonicalString()
                            val modeCode = if (isCashIn) "NON_SALE_PAY_IN" else "OPERATING_EXPENSE"
                            val intent = LocalCommandIntent(
                                operationId = OperationId.random(),
                                action = LocalAction.CASH_NON_SALE,
                                formVersion = form.version,
                                reference = sessionRef,
                                values = listOf(
                                    LocalScalarInput(LocalField.SESSION_ID, sessId),
                                    LocalScalarInput(LocalField.EXPECTED_REVISION, expRev),
                                    LocalScalarInput(LocalField.SOURCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                                    LocalScalarInput(LocalField.MODE, LocalScalarValue.Choice(modeCode)),
                                    LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal(formatMoneyCanonical(minor, currency))),
                                    LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                                    LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(nowIso)),
                                    LocalScalarInput(LocalField.REASON, LocalScalarValue.Text(trimmedNote)),
                                ),
                            )
                            when (val outcome = executeDrawerCommand(session.workflows, intent)) {
                                is DrawerCommandOutcome.Applied -> {
                                    onSaved(
                                        if (isCashIn) {
                                            posLocalText(
                                                Res.string.pos_w16_drawer_cash_in_saved_en,
                                                Res.string.pos_w16_drawer_cash_in_saved_ar,
                                            )
                                        } else {
                                            posLocalText(
                                                Res.string.pos_w16_drawer_cash_out_saved_en,
                                                Res.string.pos_w16_drawer_cash_out_saved_ar,
                                            )
                                        },
                                    )
                                }
                                is DrawerCommandOutcome.Rejected -> {
                                    errorMessage = outcome.message
                                    runtime.notifyPendingChanged()
                                }
                                is DrawerCommandOutcome.NeedsRecovery -> onPendingRecovery(outcome.problem)
                                is DrawerCommandOutcome.Unavailable -> {
                                    errorMessage = localizedProblemText(outcome.problem)
                                }
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } finally {
                            busy = false
                        }
                    }
                },
            )
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = amountInput,
                onValueChange = {
                    amountInput = sanitizeOpeningFloatInput(it)
                    errorMessage = null
                },
                singleLine = true,
                enabled = enabled && !busy,
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                label = {
                    Text(
                        posText(
                            Res.string.pos_w16_drawer_amount_label_en,
                            Res.string.pos_w16_drawer_amount_label_ar,
                            language.currencyLabel(currency),
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth().testTag("drawer-cash-move-amount-input"),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                presets.forEach { preset ->
                    PosChip(
                        selected = noteInput == preset,
                        enabled = enabled && !busy,
                        onClick = {
                            noteInput = preset
                            errorMessage = null
                        },
                        label = preset,
                    )
                }
            }
            OutlinedTextField(
                value = noteInput,
                onValueChange = {
                    noteInput = it
                    errorMessage = null
                },
                singleLine = true,
                enabled = enabled && !busy,
                shape = RoundedCornerShape(12.dp),
                label = {
                    Text(posText(Res.string.pos_w16_drawer_note_label_en, Res.string.pos_w16_drawer_note_label_ar))
                },
                placeholder = {
                    Text(
                        if (isCashIn) {
                            posText(
                                Res.string.pos_w16_drawer_note_placeholder_in_en,
                                Res.string.pos_w16_drawer_note_placeholder_in_ar,
                            )
                        } else {
                            posText(
                                Res.string.pos_w16_drawer_note_placeholder_out_en,
                                Res.string.pos_w16_drawer_note_placeholder_out_ar,
                            )
                        },
                    )
                },
                modifier = Modifier.fillMaxWidth().testTag("drawer-cash-move-note-input"),
            )
            errorMessage?.let { err ->
                Notice(
                    language.text(err),
                    caution = true,
                    code = "POS-CSH-016",
                    screen = "cash.drawer.modal.nonsale",
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DrawerDropToSafeModal(
    runtime: UkkeraRuntime,
    token: NavigationToken,
    form: LocalActionForm,
    sessionRef: com.ukkera.pos.app.LocalRecordReference,
    currency: Currency,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    onPendingRecovery: (LocalServiceProblem?) -> Unit,
) {
    val language = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    val safeChoices = remember(form) { form.referenceChoices(LocalField.RECEIVING_CUSTODY_ID) }
    var selectedSafeId by remember(safeChoices) { mutableStateOf(safeChoices.firstOrNull()?.reference?.id) }
    var amountInput by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<LocalText?>(null) }

    PosModalSheet(
        visible = true,
        onDismissRequest = { if (!busy) onDismiss() },
        title = posText(Res.string.pos_w16_drawer_drop_safe_cta_en, Res.string.pos_w16_drawer_drop_safe_cta_ar),
        subtitle = posText(Res.string.pos_w16_drawer_drop_safe_sub_en, Res.string.pos_w16_drawer_drop_safe_sub_ar),
        maxDialogWidth = 500.dp,
        footer = {
            TextButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_w16_drawer_cancel_en, Res.string.pos_w16_drawer_cancel_ar), color = Muted)
            }
            PosPrimaryButton(
                text = posText(Res.string.pos_w16_drawer_drop_safe_cta_en, Res.string.pos_w16_drawer_drop_safe_cta_ar),
                glyph = Glyph.UPLOAD,
                enabled = enabled && !busy && safeChoices.isNotEmpty(),
                onClick = {
                    val session = runtime.localSessionFor(token) ?: return@PosPrimaryButton
                    val minor = parseMoneyMinor(amountInput, currency)
                    if (minor == null || minor <= 0L) {
                        errorMessage = posLocalText(
                            Res.string.pos_w16_drawer_invalid_amount_en,
                            Res.string.pos_w16_drawer_invalid_amount_ar,
                        )
                        return@PosPrimaryButton
                    }
                    val chosenSafe = safeChoices.firstOrNull { it.reference.id == selectedSafeId } ?: safeChoices.firstOrNull()
                        ?: return@PosPrimaryButton
                    val sessId = form.initialScalar(LocalField.SESSION_ID) ?: return@PosPrimaryButton
                    val expRev = form.initialScalar(LocalField.EXPECTED_REVISION) ?: return@PosPrimaryButton
                    busy = true
                    errorMessage = null
                    scope.launch {
                        try {
                            val nowIso = UtcInstant(Clock.System.now()).canonicalString()
                            val intent = LocalCommandIntent(
                                operationId = OperationId.random(),
                                action = LocalAction.CASH_DROP_TO_SAFE,
                                formVersion = form.version,
                                reference = sessionRef,
                                values = listOf(
                                    LocalScalarInput(LocalField.SESSION_ID, sessId),
                                    LocalScalarInput(LocalField.EXPECTED_REVISION, expRev),
                                    LocalScalarInput(LocalField.TRANSFER_ID, LocalScalarValue.Identifier(DomainId.random())),
                                    LocalScalarInput(LocalField.RECEIVING_CUSTODY_ID, LocalScalarValue.Reference(chosenSafe.reference)),
                                    LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal(formatMoneyCanonical(minor, currency))),
                                    LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                                    LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(nowIso)),
                                ),
                            )
                            when (val outcome = executeDrawerCommand(session.workflows, intent)) {
                                is DrawerCommandOutcome.Applied -> onSaved()
                                is DrawerCommandOutcome.Rejected -> {
                                    errorMessage = outcome.message
                                    runtime.notifyPendingChanged()
                                }
                                is DrawerCommandOutcome.NeedsRecovery -> onPendingRecovery(outcome.problem)
                                is DrawerCommandOutcome.Unavailable -> {
                                    errorMessage = localizedProblemText(outcome.problem)
                                }
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } finally {
                            busy = false
                        }
                    }
                },
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = amountInput,
                onValueChange = {
                    amountInput = sanitizeOpeningFloatInput(it)
                    errorMessage = null
                },
                singleLine = true,
                enabled = enabled && !busy,
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                label = {
                    Text(
                        posText(
                            Res.string.pos_w16_drawer_amount_label_en,
                            Res.string.pos_w16_drawer_amount_label_ar,
                            language.currencyLabel(currency),
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = posText(Res.string.pos_w16_drawer_select_safe_en, Res.string.pos_w16_drawer_select_safe_ar),
                style = MaterialTheme.typography.labelMedium,
                color = LocalUkkeraTokens.current.text.secondary,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                safeChoices.forEach { choice ->
                    PosChip(
                        selected = choice.reference.id == (selectedSafeId ?: safeChoices.first().reference.id),
                        enabled = enabled && !busy,
                        onClick = { selectedSafeId = choice.reference.id },
                        label = sanitizeDrawerDisplayLabel(language.text(choice.label), defaultLabelForSafe()),
                        leadingGlyph = Glyph.LOCK,
                    )
                }
            }
            errorMessage?.let { err ->
                Notice(
                    language.text(err),
                    caution = true,
                    code = "POS-CSH-019",
                    screen = "cash.drawer.modal.safe.drop",
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

@Composable
private fun DrawerSimpleNameModal(
    title: String,
    fieldLabel: String,
    placeholder: String,
    noticeCode: String,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onSubmit: suspend (String) -> DrawerCommandOutcome,
    onSaved: () -> Unit,
    onPendingRecovery: (LocalServiceProblem?) -> Unit,
) {
    val language = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<LocalText?>(null) }

    PosModalSheet(
        visible = true,
        onDismissRequest = { if (!busy) onDismiss() },
        title = title,
        maxDialogWidth = 460.dp,
        footer = {
            TextButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_w16_drawer_cancel_en, Res.string.pos_w16_drawer_cancel_ar), color = Muted)
            }
            PosPrimaryButton(
                text = posText(Res.string.pos_w16_drawer_save_en, Res.string.pos_w16_drawer_save_ar),
                glyph = Glyph.CHECK,
                enabled = enabled && !busy,
                onClick = {
                    val trimmed = input.trim()
                    if (trimmed.isEmpty()) {
                        errorMessage = posLocalText(
                            Res.string.pos_w16_drawer_name_required_en,
                            Res.string.pos_w16_drawer_name_required_ar,
                        )
                        return@PosPrimaryButton
                    }
                    busy = true
                    errorMessage = null
                    scope.launch {
                        try {
                            when (val outcome = onSubmit(trimmed)) {
                                is DrawerCommandOutcome.Applied -> onSaved()
                                is DrawerCommandOutcome.Rejected -> errorMessage = outcome.message
                                is DrawerCommandOutcome.NeedsRecovery -> onPendingRecovery(outcome.problem)
                                is DrawerCommandOutcome.Unavailable -> errorMessage = localizedProblemText(outcome.problem)
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } finally {
                            busy = false
                        }
                    }
                },
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = input,
                onValueChange = {
                    input = it
                    errorMessage = null
                },
                singleLine = true,
                enabled = enabled && !busy,
                shape = RoundedCornerShape(12.dp),
                label = { Text(fieldLabel) },
                placeholder = { Text(placeholder) },
                modifier = Modifier.fillMaxWidth(),
            )
            errorMessage?.let { err ->
                when (noticeCode) {
                    "POS-CSH-018" -> Notice(
                        language.text(err),
                        caution = true,
                        code = "POS-CSH-018",
                        screen = "cash.drawer.modal.drawer",
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    "POS-CSH-020" -> Notice(
                        language.text(err),
                        caution = true,
                        code = "POS-CSH-020",
                        screen = "cash.drawer.modal.safe.add",
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    else -> Notice(
                        language.text(err),
                        caution = true,
                        code = "POS-CSH-021",
                        screen = "cash.drawer.modal.review",
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        }
    }
}

@Composable
private fun ShiftHistoryRecordCard(
    record: LocalRecord,
    language: AppLanguage,
) {
    val tokens = LocalUkkeraTokens.current
    val isCount = record.reference.kind == LocalRecordKind.CASH_COUNT
    val businessDate = record.valueByEnglishLabel("Branch business date", "Business date", "Evidence time")?.english
        ?.trim()?.take(10)?.takeUnless(::looksLikeRawUuid)
    val expectedRaw = record.valueByEnglishLabel(
        "Expected cash",
        "Expected cash at the original cut",
        "Expected at the original closing cut",
    )?.english?.trim()?.let { formatLocalizedMoneyText(it, language) }
    val countedRaw = record.valueByEnglishLabel("Counted cash")?.english?.trim()
        ?.let { formatLocalizedMoneyText(it, language) }
    val varianceRaw = record.valueByEnglishLabel("Recorded variance", "Count minus original expected")?.english?.trim()
        ?.let { formatLocalizedMoneyText(it, language) }
    val rawStatus = record.status?.english?.trim()?.uppercase().orEmpty()
    val statusLabel = when (rawStatus) {
        "SUBMITTED_CLOSED" -> posText(Res.string.pos_w16_drawer_status_closed_en, Res.string.pos_w16_drawer_status_closed_ar)
        "REVIEWED" -> posText(Res.string.pos_w16_drawer_status_reviewed_en, Res.string.pos_w16_drawer_status_reviewed_ar)
        else -> record.status?.let { humanizeRecordStatus(language.text(it), language).label }
            ?: posText(Res.string.pos_w16_drawer_status_closed_en, Res.string.pos_w16_drawer_status_closed_ar)
    }

    PosCard(padding = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (isCount) {
                        posText(Res.string.pos_w16_drawer_count_record_title_en, Res.string.pos_w16_drawer_count_record_title_ar)
                    } else {
                        posText(Res.string.pos_w16_drawer_shift_record_title_en, Res.string.pos_w16_drawer_shift_record_title_ar)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.text.primary,
                )
                businessDate?.let {
                    Text(
                        text = "\u2066${language.digits(it)}\u2069",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.text.secondary,
                    )
                }
            }
            StatusPill(
                text = statusLabel,
                info = rawStatus == "SUBMITTED_CLOSED",
            )
        }

        val metrics = buildList {
            expectedRaw?.let {
                add(posText(Res.string.pos_w16_drawer_history_expected_en, Res.string.pos_w16_drawer_history_expected_ar) to it)
            }
            countedRaw?.let {
                add(posText(Res.string.pos_w16_drawer_history_counted_en, Res.string.pos_w16_drawer_history_counted_ar) to it)
            }
            varianceRaw?.let {
                add(posText(Res.string.pos_w16_drawer_history_variance_en, Res.string.pos_w16_drawer_history_variance_ar) to it)
            }
        }
        if (metrics.isNotEmpty()) {
            HorizontalDivider(color = tokens.border.subtle)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                metrics.forEach { (label, value) ->
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.text.secondary,
                        )
                        Text(
                            text = value,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFeatureSettings = "tnum",
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = tokens.text.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
