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
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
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
import com.ukkera.pos.app.LocalRecordReference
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
import com.ukkera.pos.app.localizeDrawerName
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.peripherals.LocalPeripheralHardwareGateway
import com.ukkera.pos.app.peripherals.LocalReceiptDispatchStatus
import com.ukkera.pos.app.peripherals.LocalSaleReceiptPrinter
import com.ukkera.pos.app.resolveLocalBranchUtcOffsetMinutes
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.sanitizeOpeningFloatInput
import com.ukkera.pos.app.training.TrainingAnchorIds
import com.ukkera.pos.security.LocalAdministrationDirectory
import com.ukkera.pos.security.LocalAdministrationQuery
import com.ukkera.pos.security.LocalAdministrationReadResult
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.UtcInstant
import kotlin.math.abs
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val UUID_PATTERN = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

internal fun looksLikeRawUuid(raw: String?): Boolean {
    val trimmed = raw?.trim().orEmpty()
    return trimmed.length == 36 && UUID_PATTERN.matches(trimmed)
}

internal fun sanitizeDrawerDisplayLabel(raw: String?, fallback: String): String =
    sanitizeDisplayTitle(raw.orEmpty(), fallback)

internal enum class CloseShiftSubmitRoute {
    DELIVER_TO_SAFE,
    SUBMIT_COUNTED,
    ABORT_CLOSE_TO_SAFE_UNAVAILABLE,
    ABORT_NO_SUBMIT_FORM,
}

/**
 * Pure routing rule for closing a counted shift.
 * When [dropToSafe] is requested (and transfer is not already received), NEVER silently fall
 * through into plain [LocalAction.CASH_SUBMIT_COUNTED] if the delivery form or target safe is
 * unavailable — abort with a clear error instead.
 */
internal fun resolveCloseShiftSubmitRoute(
    dropToSafe: Boolean,
    transferReceived: Boolean,
    deliverForm: LocalActionForm?,
    chosenSafe: LocalReferenceChoice?,
    hasValidDeliverInputs: Boolean,
    submitForm: LocalActionForm?,
): CloseShiftSubmitRoute = when {
    dropToSafe && !transferReceived -> {
        if (deliverForm != null && chosenSafe != null && hasValidDeliverInputs) {
            CloseShiftSubmitRoute.DELIVER_TO_SAFE
        } else {
            CloseShiftSubmitRoute.ABORT_CLOSE_TO_SAFE_UNAVAILABLE
        }
    }
    submitForm != null -> CloseShiftSubmitRoute.SUBMIT_COUNTED
    else -> CloseShiftSubmitRoute.ABORT_NO_SUBMIT_FORM
}

internal fun formatDrawerDateOrTimestamp(
    raw: String,
    language: AppLanguage,
    utcOffsetMinutes: Int,
): String {
    val trimmed = raw.trim()
    return if (trimmed.contains('T') || trimmed.contains('t') || trimmed.contains(':')) {
        formatStoreDateTime(trimmed, language, utcOffsetMinutes)
    } else {
        formatStoreDate(trimmed, language, utcOffsetMinutes)
    }
}

private enum class DrawerHubTab { MY_SHIFT, SHIFT_HISTORY, SAFES_SETUP }
private enum class DrawerCashMoveMode { CASH_IN, CASH_OUT }
private enum class ClosedShiftModalKind { APPROVE, ADD_NOTE }

private data class ActiveClosedShiftModal(
    val kind: ClosedShiftModalKind,
    val form: LocalActionForm,
    val reference: LocalRecordReference?,
)

private data class LoadedSafeDetail(
    val safeRecord: LocalRecord,
    val availableRaw: String?,
    val receivedRaw: String?,
    val awaitingFloats: List<LocalRecord>,
    val issueFloatForm: LocalActionForm?,
    val recallFloatForms: List<LocalActionForm>,
)

private data class SafesDirectorySnapshot(
    val loading: Boolean = false,
    val drawers: List<LocalRecord> = emptyList(),
    val safes: List<LocalRecord> = emptyList(),
    val extraForms: List<LocalActionForm> = emptyList(),
    val safeDetails: Map<DomainId, LoadedSafeDetail> = emptyMap(),
)

private sealed interface DrawerCommandOutcome {
    data class Applied(val recorded: LocalOperationResult.Recorded) : DrawerCommandOutcome
    data class Rejected(val message: LocalText) : DrawerCommandOutcome
    data class NeedsRecovery(val problem: LocalServiceProblem?) : DrawerCommandOutcome
    data class Unavailable(val problem: LocalServiceProblem) : DrawerCommandOutcome
}

private fun quickCashPresetsMinor(currency: Currency): List<Long> {
    val unit = when (currency.fractionDigits) {
        0 -> 1L
        1 -> 10L
        2 -> 100L
        3 -> 1000L
        else -> 100L
    }
    return listOf(50L * unit, 100L * unit, 200L * unit, 500L * unit)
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
    val drawerId: String?,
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
    val resolvedDrawerId = matchingDrawer?.reference?.id?.value ?: rawDrawerId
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
        drawerId = resolvedDrawerId,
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
 * Clean, 1-click commercial Cash Drawer Hub with 3 focused tabs (`My Shift`, `Shift History`,
 * and `Safes & Setup` for managers/safe holders). Zero raw UUIDs, zero legacy manual-form drop-out,
 * and complete EN LTR & AR RTL support.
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
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val scope = rememberCoroutineScope()
    val localOffsetMinutes = remember { resolveLocalBranchUtcOffsetMinutes() }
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
    var closedShiftModal by remember { mutableStateOf<ActiveClosedShiftModal?>(null) }
    var receiveFloatModalForm by remember { mutableStateOf<LocalActionForm?>(null) }
    var receiveSafeModalOpen by remember { mutableStateOf(false) }
    var issueFloatModalOpen by remember { mutableStateOf(false) }
    var recallFloatModalForm by remember { mutableStateOf<LocalActionForm?>(null) }
    var assignHandlerModalOpen by remember { mutableStateOf(false) }
    var depositModalForm by remember { mutableStateOf<LocalActionForm?>(null) }

    // Safes & Setup directory state loaded directly without disturbing My Shift
    var safesSnapshot by remember(controller) { mutableStateOf(SafesDirectorySnapshot()) }
    var safesRefreshNonce by remember(controller) { mutableIntStateOf(0) }
    // Preserve discovered closed shifts so selecting one from the picker never empties the picker list.
    var knownClosedShifts by remember(controller) { mutableStateOf<List<LocalRecord>>(emptyList()) }

    val page = state.page
    val forms = page?.forms.orEmpty()
    val allAvailableForms = remember(forms, safesSnapshot.extraForms) {
        (forms + safesSnapshot.extraForms).distinctBy { it.action }
    }
    val nonSaleForm = remember(forms) { forms.firstOrNull { it.action == LocalAction.CASH_NON_SALE } }
    val beginCloseForm = remember(forms) { forms.firstOrNull { it.action == LocalAction.CASH_BEGIN_CLOSE } }
    val cancelCloseForm = remember(forms) { forms.firstOrNull { it.action == LocalAction.CASH_CANCEL_CLOSE } }
    val recordCountForm = remember(forms) { forms.firstOrNull { it.action == LocalAction.CASH_RECORD_COUNT } }
    val submitCountedForm = remember(forms) { forms.firstOrNull { it.action == LocalAction.CASH_SUBMIT_COUNTED } }
    val deliverCountedForm = remember(forms) { forms.firstOrNull { it.action == LocalAction.CASH_DELIVER_COUNTED } }
    val dropToSafeForm = remember(allAvailableForms) { allAvailableForms.firstOrNull { it.action == LocalAction.CASH_DROP_TO_SAFE } }
    val drawerConfigureForm = remember(allAvailableForms) { allAvailableForms.firstOrNull { it.action == LocalAction.DRAWER_CONFIGURE } }
    val safeConfigureForm = remember(allAvailableForms) { allAvailableForms.firstOrNull { it.action == LocalAction.SAFE_CONFIGURE } }
    val custodianConfigureForm = remember(allAvailableForms) { allAvailableForms.firstOrNull { it.action == LocalAction.CUSTODIAN_CONFIGURE } }
    val reviewCloseForm = remember(forms) { forms.firstOrNull { it.action == LocalAction.CASH_REVIEW_CLOSE } }
    val addCloseNoteForm = remember(forms) { forms.firstOrNull { it.action == LocalAction.CASH_ADD_CLOSE_NOTE } }
    val receiveFloatForms = remember(forms) { forms.filter { it.action == LocalAction.CASH_RECEIVE_SAFE_FLOAT } }
    val depositCollectForm = remember(forms) { forms.firstOrNull { it.action == LocalAction.DEPOSIT_COLLECT } }
    val depositReturnForm = remember(forms) { forms.firstOrNull { it.action == LocalAction.DEPOSIT_RETURN } }

    val activeSessionRecord = remember(page) {
        page?.records?.firstOrNull {
            it.reference.kind == LocalRecordKind.CASH_SESSION &&
                it.status?.english?.trim()?.uppercase() in setOf("OPEN", "CLOSING")
        }
    }
    val closedShifts = remember(page) {
        page?.records.orEmpty().filter { rec ->
            rec.reference.kind == LocalRecordKind.CASH_SESSION &&
                rec.status?.english?.trim()?.uppercase() in setOf("SUBMITTED_CLOSED", "REVIEWED")
        }
    }
    val countRecords = remember(page) {
        page?.records.orEmpty().filter { rec -> rec.reference.kind == LocalRecordKind.CASH_COUNT }
    }
    val floatRecords = remember(page) {
        page?.records.orEmpty().filter { it.reference.kind == LocalRecordKind.SAFE_FLOAT }
    }
    val pendingTransferRecords = remember(page) {
        page?.records.orEmpty().filter { it.reference.kind == LocalRecordKind.TRANSFER }
    }
    val knownCashSessions = remember(page) {
        page?.records.orEmpty().filter { it.reference.kind == LocalRecordKind.CASH_SESSION }
    }
    val allRecallForms = remember(safesSnapshot.safeDetails) {
        safesSnapshot.safeDetails.values.flatMap { it.recallFloatForms }
    }
    val anyIssueFloatForm = remember(safesSnapshot.safeDetails) {
        safesSnapshot.safeDetails.values.firstNotNullOfOrNull { it.issueFloatForm }
    }
    val awaitingFloatsAcrossSafes = remember(safesSnapshot.safeDetails) {
        safesSnapshot.safeDetails.values.flatMap { detail ->
            detail.awaitingFloats.map { rec -> rec to detail.recallFloatForms }
        }
    }

    LaunchedEffect(closedShifts, state.reference, uiHints.canViewCashClosedReview) {
        if (!uiHints.canViewCashClosedReview) {
            knownClosedShifts = emptyList()
        } else if (closedShifts.isNotEmpty()) {
            val merged = LinkedHashMap<DomainId, LocalRecord>()
            if (state.reference == null) {
                closedShifts.forEach { merged[it.reference.id] = it }
            } else {
                knownClosedShifts.forEach { merged[it.reference.id] = it }
                closedShifts.forEach { merged[it.reference.id] = it }
            }
            knownClosedShifts = merged.values.take(200)
        }
    }
    val activeShift = remember(activeSessionRecord, page, branchCurrency, rememberedDrawerLabel, defaultDrawerLabel, language) {
        if (activeSessionRecord != null && page != null) {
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

    val showSafesTab = uiHints.canViewCashSafeAndTransfers ||
        drawerConfigureForm != null ||
        safeConfigureForm != null ||
        custodianConfigureForm != null ||
        dropToSafeForm != null ||
        depositCollectForm != null ||
        depositReturnForm != null

    val effectiveTab = if (!showSafesTab && selectedTab == DrawerHubTab.SAFES_SETUP) {
        DrawerHubTab.MY_SHIFT
    } else {
        selectedTab
    }

    // Ensure MY_SHIFT fetches closeToSafe safe choices whenever a shift is closing and safes are accessible.
    LaunchedEffect(effectiveTab, activeShift?.statusCode, uiHints.canViewCashSafeAndTransfers, state.cashQuery.closeToSafe, state.working) {
        if (effectiveTab == DrawerHubTab.MY_SHIFT &&
            activeShift?.statusCode == "CLOSING" &&
            uiHints.canViewCashSafeAndTransfers &&
            !state.cashQuery.closeToSafe &&
            !state.working
        ) {
            controller.selectCash(
                LocalCashUiQuery(section = LocalCashSection.MY_CASH, closeToSafe = true, showCounts = false),
                token,
            )
        }
    }

    // Load Drawers & Safes overview cleanly whenever Safes & Setup tab is opened or refreshed.
    // Keyed strictly on tab + explicit refresh nonce (not every `page` update) and fetches safe
    // balances concurrently to eliminate the sequential N+1 RPC waterfall.
    LaunchedEffect(effectiveTab, safesRefreshNonce) {
        if (effectiveTab != DrawerHubTab.SAFES_SETUP) return@LaunchedEffect
        val session = runtime.localSessionFor(token) ?: return@LaunchedEffect
        safesSnapshot = safesSnapshot.copy(loading = true)
        try {
            val safesRead = session.workflows.read(
                LocalWorkflowQuery(
                    workflow = LocalWorkflow.CASH,
                    search = "safes",
                    cash = LocalCashUiQuery(section = LocalCashSection.MY_CASH, showCounts = false),
                ),
            )
            val safesPage = (safesRead as? LocalReadResult.Available)?.page
            val discoveredSafes = safesPage?.records
                ?.filter { it.reference.kind == LocalRecordKind.SAFE }
                .orEmpty()
            val discoveredDrawers = buildList {
                page?.records?.filter { it.reference.kind == LocalRecordKind.DRAWER }?.let(::addAll)
                safesPage?.records?.filter { it.reference.kind == LocalRecordKind.DRAWER }?.let(::addAll)
            }.distinctBy { it.reference.id }

            val mergedForms = safesPage?.forms.orEmpty()
            val existingDetails = safesSnapshot.safeDetails.toMutableMap()
            // Probe safe balance/float details concurrently for up to 4 safes without swallowing cancellation.
            val fetchedDetails = coroutineScope {
                discoveredSafes.take(4).map { safeRec ->
                    async {
                        val detailRead = try {
                            session.workflows.read(
                                LocalWorkflowQuery(
                                    workflow = LocalWorkflow.CASH,
                                    reference = safeRec.reference,
                                    cash = LocalCashUiQuery(section = LocalCashSection.SAFE_BALANCE, showCounts = false),
                                ),
                            )
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Throwable) {
                            null
                        }
                        val detailPage = (detailRead as? LocalReadResult.Available)?.page ?: return@async null
                        val safeDetailRec = detailPage.records.firstOrNull { it.reference.kind == LocalRecordKind.SAFE }
                            ?: return@async null
                        val availableRaw = detailPage.records
                            .filter { it.reference.kind == LocalRecordKind.SAFE }
                            .firstNotNullOfOrNull { it.valueByEnglishLabel("Available in safe")?.english?.trim() }
                        val receivedRaw = detailPage.records
                            .filter { it.reference.kind == LocalRecordKind.SAFE }
                            .firstNotNullOfOrNull { it.valueByEnglishLabel("Recorded received")?.english?.trim() }
                        val awaiting = detailPage.records.filter { it.reference.kind == LocalRecordKind.SAFE_FLOAT }
                        safeRec.reference.id to LoadedSafeDetail(
                            safeRecord = safeDetailRec,
                            availableRaw = availableRaw,
                            receivedRaw = receivedRaw,
                            awaitingFloats = awaiting,
                            issueFloatForm = detailPage.forms.firstOrNull { it.action == LocalAction.CASH_ISSUE_SAFE_FLOAT },
                            recallFloatForms = detailPage.forms.filter { it.action == LocalAction.CASH_RECALL_SAFE_FLOAT },
                        )
                    }
                }.awaitAll().filterNotNull()
            }
            fetchedDetails.forEach { (id, detail) -> existingDetails[id] = detail }
            safesSnapshot = SafesDirectorySnapshot(
                loading = false,
                drawers = discoveredDrawers,
                safes = discoveredSafes,
                extraForms = mergedForms,
                safeDetails = existingDetails,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            safesSnapshot = safesSnapshot.copy(loading = false)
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
        safesRefreshNonce += 1
    }

    fun onMutationRecovery(problem: LocalServiceProblem?) {
        if (problem == LocalServiceProblem.SESSION_ENDED) {
            runtime.localSessionFor(token)?.let { runtime.localSessionEnded(it) }
        }
        controller.refreshPending(runtime.navigator.token())
        runtime.notifyPendingChanged()
    }

    fun openClosedShiftAction(record: LocalRecord, kind: ClosedShiftModalKind) {
        if (actionBusy) return
        val targetAction = if (kind == ClosedShiftModalKind.APPROVE) {
            LocalAction.CASH_REVIEW_CLOSE
        } else {
            LocalAction.CASH_ADD_CLOSE_NOTE
        }
        val directForm = forms.firstOrNull { it.action == targetAction }
        if (directForm != null &&
            (directForm.initialScalar(LocalField.SESSION_ID) as? LocalScalarValue.Identifier)?.value == record.reference.id
        ) {
            closedShiftModal = ActiveClosedShiftModal(kind, directForm, record.reference)
            return
        }
        val session = runtime.localSessionFor(token) ?: return
        actionBusy = true
        inlineError = null
        scope.launch {
            try {
                val read = session.workflows.read(
                    LocalWorkflowQuery(
                        workflow = LocalWorkflow.CASH,
                        reference = record.reference,
                        cash = LocalCashUiQuery(section = LocalCashSection.CLOSED_REVIEW, showCounts = false),
                    ),
                )
                val loadedForm = (read as? LocalReadResult.Available)?.page?.forms
                    ?.firstOrNull { it.action == targetAction }
                if (loadedForm != null) {
                    closedShiftModal = ActiveClosedShiftModal(kind, loadedForm, record.reference)
                } else if (read is LocalReadResult.Unavailable) {
                    inlineError = localizedProblemText(read.problem)
                } else {
                    inlineError = posLocalText(
                        Res.string.pos_w17_drawer_history_review_load_err_en,
                        Res.string.pos_w17_drawer_history_review_load_err_ar,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } finally {
                actionBusy = false
            }
        }
    }

    fun inspectSafeByRef(safeRef: LocalRecordReference) {
        if (actionBusy) return
        val session = runtime.localSessionFor(token) ?: return
        actionBusy = true
        inlineError = null
        scope.launch {
            try {
                val read = session.workflows.read(
                    LocalWorkflowQuery(
                        workflow = LocalWorkflow.CASH,
                        reference = safeRef,
                        cash = LocalCashUiQuery(section = LocalCashSection.SAFE_BALANCE, showCounts = false),
                    ),
                )
                val detailPage = (read as? LocalReadResult.Available)?.page
                val safeRec = detailPage?.records?.firstOrNull { it.reference.kind == LocalRecordKind.SAFE }
                if (detailPage != null && safeRec != null) {
                    val availableRaw = detailPage.records
                        .filter { it.reference.kind == LocalRecordKind.SAFE }
                        .firstNotNullOfOrNull { it.valueByEnglishLabel("Available in safe")?.english?.trim() }
                    val receivedRaw = detailPage.records
                        .filter { it.reference.kind == LocalRecordKind.SAFE }
                        .firstNotNullOfOrNull { it.valueByEnglishLabel("Recorded received")?.english?.trim() }
                    val detail = LoadedSafeDetail(
                        safeRecord = safeRec,
                        availableRaw = availableRaw,
                        receivedRaw = receivedRaw,
                        awaitingFloats = detailPage.records.filter { it.reference.kind == LocalRecordKind.SAFE_FLOAT },
                        issueFloatForm = detailPage.forms.firstOrNull { it.action == LocalAction.CASH_ISSUE_SAFE_FLOAT },
                        recallFloatForms = detailPage.forms.filter { it.action == LocalAction.CASH_RECALL_SAFE_FLOAT },
                    )
                    safesSnapshot = safesSnapshot.copy(
                        safeDetails = safesSnapshot.safeDetails + (safeRef.id to detail),
                    )
                } else if (read is LocalReadResult.Unavailable) {
                    inlineError = localizedProblemText(read.problem)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } finally {
                actionBusy = false
            }
        }
    }

    val visibleTabs = buildList {
        add(
            DrawerHubTab.MY_SHIFT to PosTabItem(
                id = DrawerHubTab.MY_SHIFT.name,
                label = posText(Res.string.pos_w16_drawer_tab_my_shift_en, Res.string.pos_w16_drawer_tab_my_shift_ar),
                glyph = Glyph.WALLET,
            ),
        )
        add(
            DrawerHubTab.SHIFT_HISTORY to PosTabItem(
                id = DrawerHubTab.SHIFT_HISTORY.name,
                label = posText(Res.string.pos_w16_drawer_tab_history_en, Res.string.pos_w16_drawer_tab_history_ar),
                glyph = Glyph.CLOCK,
            ),
        )
        if (showSafesTab) {
            add(
                DrawerHubTab.SAFES_SETUP to PosTabItem(
                    id = DrawerHubTab.SAFES_SETUP.name,
                    label = posText(Res.string.pos_w17_drawer_tab_safes_setup_en, Res.string.pos_w17_drawer_tab_safes_setup_ar),
                    glyph = Glyph.LOCK,
                ),
            )
        }
    }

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
                            tabs = visibleTabs.map { it.second },
                            selectedIndex = visibleTabs.indexOfFirst { it.first == effectiveTab }.coerceAtLeast(0),
                            onSelect = { idx ->
                                val next = visibleTabs.getOrNull(idx)?.first ?: DrawerHubTab.MY_SHIFT
                                selectedTab = next
                                inlineError = null
                                when (next) {
                                    DrawerHubTab.MY_SHIFT -> {
                                        val wantCloseToSafe = uiHints.canViewCashSafeAndTransfers
                                        if (state.cashQuery.section != LocalCashSection.MY_CASH ||
                                            state.cashQuery.showCounts ||
                                            state.cashQuery.closeToSafe != wantCloseToSafe ||
                                            state.reference != null ||
                                            state.search.isNotEmpty()
                                        ) {
                                            if (state.search.isNotEmpty()) controller.changeSearch("", token)
                                            if (state.reference != null) controller.selectRecord(null, token)
                                            controller.selectCash(
                                                LocalCashUiQuery(
                                                    section = LocalCashSection.MY_CASH,
                                                    closeToSafe = wantCloseToSafe,
                                                    showCounts = false,
                                                ),
                                                token,
                                            )
                                        }
                                    }
                                    DrawerHubTab.SHIFT_HISTORY -> {
                                        if (uiHints.canViewCashClosedReview) {
                                            if (state.search.isNotEmpty()) controller.changeSearch("", token)
                                            if (state.reference != null) controller.selectRecord(null, token)
                                            controller.selectCash(
                                                LocalCashUiQuery(section = LocalCashSection.CLOSED_REVIEW, showCounts = false),
                                                token,
                                            )
                                        }
                                    }
                                    DrawerHubTab.SAFES_SETUP -> {
                                        safesRefreshNonce += 1
                                    }
                                }
                            },
                            scrollable = compact && visibleTabs.size > 2,
                            modifier = Modifier
                                .testTag("drawer-hub-tabs")
                                .spotlightAnchor(TrainingAnchorIds.DRAWER_TABS),
                        )
                    }
                }

                item(key = "drawer-hub-progress") {
                    PosFixedProgressSlot(visible = state.working || actionBusy || safesSnapshot.loading)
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
                                    Res.string.pos_w17_drawer_pending_notice_en,
                                    Res.string.pos_w17_drawer_pending_notice_ar,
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

                when (effectiveTab) {
                    DrawerHubTab.MY_SHIFT -> {
                        if (activeShift == null) {
                            // State A: No open shift
                            item(key = "drawer-hub-state-a-open-shift") {
                                val actorId = runtimePresentation.display?.actorId
                                val readiness = remember(page, branchCurrency, actorId, language) {
                                    page?.let {
                                        classifyCashShiftReadiness(
                                            page = it,
                                            fallbackCurrency = branchCurrency,
                                            actorId = actorId,
                                            language = language,
                                        )
                                    } ?: CashShiftReadiness.Unavailable
                                }
                                Box(Modifier.fillMaxWidth().spotlightAnchor(TrainingAnchorIds.DRAWER_OPEN_SHIFT)) {
                                    LocalCashQuickOpenShiftCard(
                                        runtime = runtime,
                                        token = token,
                                        readiness = readiness,
                                        branchCurrency = branchCurrency,
                                        enabled = state.canStart && controlsEnabled,
                                        onCompleted = { summary -> onRefreshAfterMutation(summary) },
                                        onPendingRecovery = { onMutationRecovery(null) },
                                        onDrawerLabelOpened = { label -> rememberedDrawerLabel = label },
                                        onRefresh = { controller.refresh(token) },
                                    )
                                }
                            }
                        } else if (activeShift.statusCode == "OPEN") {
                            // State B: Active Open Shift
                            item(key = "drawer-hub-state-b-hero") {
                                OpenShiftHeroCard(
                                    shift = activeShift,
                                    compact = compact,
                                    modifier = Modifier.spotlightAnchor(TrainingAnchorIds.DRAWER_HERO),
                                )
                            }
                            if (receiveFloatForms.isNotEmpty()) {
                                item(key = "drawer-hub-pending-floats") {
                                    PendingFloatsToAcceptCard(
                                        receiveFloatForms = receiveFloatForms,
                                        floatRecords = floatRecords,
                                        language = language,
                                        enabled = controlsEnabled,
                                        onAccept = { form -> receiveFloatModalForm = form },
                                    )
                                }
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
                                        if (actionBusy) return@OpenShiftActionGrid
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
                    }

                    DrawerHubTab.SHIFT_HISTORY -> {
                        item(key = "drawer-history-header-bar") {
                            Box(Modifier.fillMaxWidth().spotlightAnchor(TrainingAnchorIds.DRAWER_HISTORY_REVIEWS)) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f, fill = false),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = posText(
                                                Res.string.pos_w17_drawer_reviews_heading_en,
                                                Res.string.pos_w17_drawer_reviews_heading_ar,
                                            ),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = tokens.text.primary,
                                        )
                                        Text(
                                            text = posText(
                                                Res.string.pos_w17_drawer_reviews_sub_en,
                                                Res.string.pos_w17_drawer_reviews_sub_ar,
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = tokens.text.secondary,
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (uiHints.canViewCashClosedReview && state.reference != null) {
                                            PosSecondaryButton(
                                                text = posText(
                                                    Res.string.pos_w17_drawer_history_back_to_list_en,
                                                    Res.string.pos_w17_drawer_history_back_to_list_ar,
                                                ),
                                                glyph = Glyph.BACK,
                                                enabled = controlsEnabled,
                                                onClick = {
                                                    controller.changeSearch("", token)
                                                    controller.selectRecord(null, token)
                                                    controller.selectCash(
                                                        LocalCashUiQuery(section = LocalCashSection.CLOSED_REVIEW, showCounts = false),
                                                        token,
                                                    )
                                                },
                                            )
                                        }
                                        if (uiHints.canViewCashClosedReview) {
                                            PosChip(
                                                selected = false,
                                                enabled = controlsEnabled,
                                                onClick = {
                                                    controller.selectCash(
                                                        LocalCashUiQuery(section = LocalCashSection.CLOSED_REVIEW, showCounts = false),
                                                        token,
                                                    )
                                                },
                                                label = posText(
                                                    Res.string.pos_w17_drawer_history_refresh_en,
                                                    Res.string.pos_w17_drawer_history_refresh_ar,
                                                ),
                                                leadingGlyph = Glyph.REFRESH,
                                            )
                                        } else if (activeShift != null && !state.cashQuery.showCounts) {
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
                            }
                        }

                        if (closedShifts.isEmpty() && countRecords.isEmpty()) {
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
                            if (closedShifts.isNotEmpty()) {
                                val cols = if (compact) 1 else 2
                                val rows = closedShifts.chunked(cols)
                                items(
                                    rows,
                                    key = { row -> row.joinToString("|") { it.reference.id.value } },
                                ) { rowRecords ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        rowRecords.forEach { rec ->
                                            ClosedShiftReviewCard(
                                                record = rec,
                                                currency = branchCurrency,
                                                defaultDrawerLabel = defaultDrawerLabel,
                                                language = language,
                                                canReview = uiHints.canViewCashClosedReview,
                                                enabled = controlsEnabled,
                                                onApprove = { openClosedShiftAction(rec, ClosedShiftModalKind.APPROVE) },
                                                onAddNote = { openClosedShiftAction(rec, ClosedShiftModalKind.ADD_NOTE) },
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                        if (rowRecords.size < cols) {
                                            Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }

                            if (countRecords.isNotEmpty()) {
                                items(
                                    countRecords,
                                    key = { "history-count-${it.reference.id.value}" },
                                ) { rec ->
                                    ShiftHistoryRecordCard(
                                        record = rec,
                                        language = language,
                                    )
                                }
                            }
                        }

                        // Human-friendly closed-shift picker + subtle trailing support lookup modal (zero inline raw ID fields)
                        if (uiHints.canViewCashClosedReview) {
                            item(key = "drawer-history-lookup") {
                                val pickerSourceShifts = remember(knownClosedShifts, closedShifts) {
                                    if (knownClosedShifts.isEmpty()) {
                                        closedShifts
                                    } else {
                                        val merged = LinkedHashMap<DomainId, LocalRecord>()
                                        knownClosedShifts.forEach { merged[it.reference.id] = it }
                                        closedShifts.forEach { merged[it.reference.id] = it }
                                        merged.values.toList()
                                    }
                                }
                                val closedShiftOptions = remember(pickerSourceShifts, defaultDrawerLabel, language, localOffsetMinutes) {
                                    pickerSourceShifts.map { rec ->
                                        val drawerName = sanitizeDrawerDisplayLabel(localizeDrawerName(language.text(rec.title), language), defaultDrawerLabel)
                                        val dateStr = rec.valueByEnglishLabel("Branch business date", "Business date", "Date")?.english
                                            ?.trim()?.takeUnless { it.isEmpty() || looksLikeRawUuid(it) }
                                        val countedStr = rec.valueByEnglishLabel("Counted cash")?.english?.trim()
                                            ?.let { formatLocalizedMoneyText(it, language) }
                                        val subtitleParts = listOfNotNull(
                                            dateStr?.let { formatDrawerDateOrTimestamp(it, language, localOffsetMinutes) },
                                            countedStr,
                                        )
                                        val rawStatus = rec.status?.english?.trim()?.uppercase().orEmpty()
                                        val statusBadge = if (rawStatus == "SUBMITTED_CLOSED") {
                                            posResolvedText(
                                                language,
                                                Res.string.pos_w17_drawer_status_needs_review_en,
                                                Res.string.pos_w17_drawer_status_needs_review_ar,
                                            )
                                        } else {
                                            posResolvedText(
                                                language,
                                                Res.string.pos_w16_drawer_status_reviewed_en,
                                                Res.string.pos_w16_drawer_status_reviewed_ar,
                                            )
                                        }
                                        PosPickerOption(
                                            id = rec.reference.id.value,
                                            value = rec,
                                            title = drawerName,
                                            subtitle = subtitleParts.joinToString(" · ").takeIf { it.isNotBlank() },
                                            badge = statusBadge,
                                        )
                                    }
                                }
                                val selectedClosedOption = remember(closedShiftOptions, state.reference) {
                                    val refId = state.reference?.id ?: return@remember null
                                    closedShiftOptions.firstOrNull { it.value.reference.id == refId }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    PosSearchablePickerField(
                                        selected = selectedClosedOption,
                                        options = closedShiftOptions,
                                        onSelect = { opt ->
                                            if (opt != null) {
                                                controller.changeSearch("", token)
                                                controller.selectRecord(opt.value.reference, token)
                                                controller.selectCash(
                                                    LocalCashUiQuery(section = LocalCashSection.CLOSED_REVIEW, showCounts = false),
                                                    token,
                                                )
                                            } else {
                                                controller.changeSearch("", token)
                                                controller.selectRecord(null, token)
                                                controller.selectCash(
                                                    LocalCashUiQuery(section = LocalCashSection.CLOSED_REVIEW, showCounts = false),
                                                    token,
                                                )
                                            }
                                        },
                                        label = posText(
                                            Res.string.pos_w18_drawer_history_picker_label_en,
                                            Res.string.pos_w18_drawer_history_picker_label_ar,
                                        ),
                                        placeholder = posText(
                                            Res.string.pos_w18_drawer_history_picker_placeholder_en,
                                            Res.string.pos_w18_drawer_history_picker_placeholder_ar,
                                        ),
                                        clearable = state.reference != null,
                                        enabled = controlsEnabled,
                                        testTag = "drawer-history-shift-picker",
                                        modifier = Modifier.weight(1f),
                                    )
                                    DrawerSupportLookupIconButton(
                                        title = posText(
                                            Res.string.pos_w17_drawer_history_ref_title_en,
                                            Res.string.pos_w17_drawer_history_ref_title_ar,
                                        ),
                                        subtitle = posText(
                                            Res.string.pos_w17_drawer_history_ref_sub_en,
                                            Res.string.pos_w17_drawer_history_ref_sub_ar,
                                        ),
                                        fieldLabel = posText(
                                            Res.string.pos_w17_drawer_history_ref_label_en,
                                            Res.string.pos_w17_drawer_history_ref_label_ar,
                                        ),
                                        confirmLabel = posText(
                                            Res.string.pos_w16_drawer_history_lookup_cta_en,
                                            Res.string.pos_w16_drawer_history_lookup_cta_ar,
                                        ),
                                        initialValue = state.search,
                                        enabled = controlsEnabled,
                                        requireValidDomainId = false,
                                        testTag = "drawer-history-support-lookup-btn",
                                        onApply = { rawCode ->
                                            controller.changeSearch(rawCode, token)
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

                    DrawerHubTab.SAFES_SETUP -> {
                        item(key = "drawer-safes-header") {
                            Box(Modifier.fillMaxWidth().spotlightAnchor(TrainingAnchorIds.DRAWER_SAFES_TAB)) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f, fill = false),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = posText(
                                                Res.string.pos_w17_drawer_safes_overview_title_en,
                                                Res.string.pos_w17_drawer_safes_overview_title_ar,
                                            ),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = tokens.text.primary,
                                        )
                                        Text(
                                            text = posText(
                                                Res.string.pos_w17_drawer_safes_overview_sub_en,
                                                Res.string.pos_w17_drawer_safes_overview_sub_ar,
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = tokens.text.secondary,
                                        )
                                    }
                                    PosChip(
                                        selected = false,
                                        enabled = controlsEnabled,
                                        onClick = {
                                            safesRefreshNonce += 1
                                            controller.refresh(token)
                                        },
                                        label = posText(
                                            Res.string.pos_w17_drawer_load_safes_cta_en,
                                            Res.string.pos_w17_drawer_load_safes_cta_ar,
                                        ),
                                        leadingGlyph = Glyph.REFRESH,
                                    )
                                }
                            }
                        }

                        // Responsive 2-column Drawers & Safes Overview
                        item(key = "drawer-safes-overview-cards") {
                            val drawersCard: @Composable (Modifier) -> Unit = { m ->
                                DrawersOverviewCard(
                                    drawers = safesSnapshot.drawers,
                                    activeShift = activeShift,
                                    defaultDrawerLabel = defaultDrawerLabel,
                                    language = language,
                                    canAddDrawer = drawerConfigureForm != null,
                                    enabled = controlsEnabled,
                                    onAddDrawer = { addDrawerModalOpen = true },
                                    modifier = m,
                                )
                            }
                            val safesCard: @Composable (Modifier) -> Unit = { m ->
                                SafesOverviewCard(
                                    safes = safesSnapshot.safes,
                                    safeDetails = safesSnapshot.safeDetails,
                                    language = language,
                                    canAddSafe = safeConfigureForm != null,
                                    enabled = controlsEnabled,
                                    onInspectSafe = ::inspectSafeByRef,
                                    onAddSafe = { addSafeModalOpen = true },
                                    modifier = m,
                                )
                            }
                            if (compact) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    drawersCard(Modifier.fillMaxWidth())
                                    safesCard(Modifier.fillMaxWidth())
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    drawersCard(Modifier.weight(1f))
                                    safesCard(Modifier.weight(1f))
                                }
                            }
                        }

                        // Unaccepted floats waiting on owned safes (1-tap Recall)
                        if (awaitingFloatsAcrossSafes.isNotEmpty()) {
                            item(key = "drawer-safes-unaccepted-floats") {
                                PosCard(padding = PaddingValues(16.dp)) {
                                    CardHeading(
                                        title = posText(
                                            Res.string.pos_w17_drawer_unaccepted_floats_title_en,
                                            Res.string.pos_w17_drawer_unaccepted_floats_title_ar,
                                        ),
                                    )
                                    awaitingFloatsAcrossSafes.forEach { (floatRec, recallForms) ->
                                        val amountRaw = floatRec.valueByEnglishLabel("Amount")?.english?.trim()
                                            ?.let { formatLocalizedMoneyText(it, language) }
                                        val matchingRecall = recallForms.firstOrNull { form ->
                                            (form.initialScalar(LocalField.TRANSFER_ID) as? LocalScalarValue.Identifier)?.value == floatRec.reference.id
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(
                                                    text = amountRaw ?: "—",
                                                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = tokens.text.primary,
                                                )
                                                StatusPill(
                                                    text = posText(
                                                        Res.string.pos_w19_drawer_status_awaiting_receipt_en,
                                                        Res.string.pos_w19_drawer_status_awaiting_receipt_ar,
                                                    ),
                                                    caution = true,
                                                )
                                            }
                                            if (matchingRecall != null) {
                                                PosSecondaryButton(
                                                    text = posText(
                                                        Res.string.pos_w17_drawer_recall_float_cta_en,
                                                        Res.string.pos_w17_drawer_recall_float_cta_ar,
                                                    ),
                                                    glyph = Glyph.BACK,
                                                    enabled = controlsEnabled,
                                                    onClick = { recallFloatModalForm = matchingRecall },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Safe Transfers, Floats & Setup Action Grid
                        item(key = "drawer-safes-action-grid") {
                            SafesAndSetupActionGrid(
                                compact = compact,
                                enabled = controlsEnabled,
                                canDropToSafe = dropToSafeForm != null && activeShift?.statusCode == "OPEN",
                                showDropHint = dropToSafeForm == null && activeShift == null && uiHints.canViewCashSafeAndTransfers,
                                canReceiveSafe = uiHints.canViewCashSafeAndTransfers,
                                canIssueFloat = uiHints.canViewCashSafeAndTransfers && (anyIssueFloatForm != null || safesSnapshot.safes.isNotEmpty()),
                                canReceiveFloat = receiveFloatForms.isNotEmpty(),
                                canRecallFloat = allRecallForms.isNotEmpty(),
                                canAssignHandler = custodianConfigureForm != null,
                                canDepositCollect = depositCollectForm != null,
                                canDepositReturn = depositReturnForm != null,
                                onDropToSafe = { dropSafeModalOpen = true },
                                onReceiveSafe = { receiveSafeModalOpen = true },
                                onIssueFloat = { issueFloatModalOpen = true },
                                onReceiveFloat = { receiveFloatForms.firstOrNull()?.let { receiveFloatModalForm = it } },
                                onRecallFloat = { allRecallForms.firstOrNull()?.let { recallFloatModalForm = it } },
                                onAssignHandler = { assignHandlerModalOpen = true },
                                onDepositCollect = { depositCollectForm?.let { depositModalForm = it } },
                                onDepositReturn = { depositReturnForm?.let { depositModalForm = it } },
                            )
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

    // 1-screen modal: Approve Closed Shift OR Add Follow-Up Close Note
    val activeClosedModal = closedShiftModal
    if (activeClosedModal != null) {
        val isApprove = activeClosedModal.kind == ClosedShiftModalKind.APPROVE
        DrawerSimpleNameModal(
            title = if (isApprove) {
                posText(Res.string.pos_w16_drawer_approve_close_title_en, Res.string.pos_w16_drawer_approve_close_title_ar)
            } else {
                posText(Res.string.pos_w17_drawer_add_note_title_en, Res.string.pos_w17_drawer_add_note_title_ar)
            },
            fieldLabel = posText(Res.string.pos_w16_drawer_note_label_en, Res.string.pos_w16_drawer_note_label_ar),
            placeholder = if (isApprove) {
                posText(Res.string.pos_w16_drawer_approve_close_sub_en, Res.string.pos_w16_drawer_approve_close_sub_ar)
            } else {
                posText(Res.string.pos_w17_drawer_add_note_placeholder_en, Res.string.pos_w17_drawer_add_note_placeholder_ar)
            },
            noticeCode = if (isApprove) "POS-CSH-021" else "POS-CSH-022",
            enabled = controlsEnabled,
            onDismiss = { closedShiftModal = null },
            onSubmit = { reason ->
                val session = runtime.localSessionFor(token)
                    ?: return@DrawerSimpleNameModal DrawerCommandOutcome.Unavailable(LocalServiceProblem.SESSION_ENDED)
                val modalForm = activeClosedModal.form
                val sessionId = modalForm.initialScalar(LocalField.SESSION_ID)
                    ?: return@DrawerSimpleNameModal DrawerCommandOutcome.Unavailable(LocalServiceProblem.INVALID_INPUT)
                val expectedRev = modalForm.initialScalar(LocalField.EXPECTED_REVISION)
                    ?: return@DrawerSimpleNameModal DrawerCommandOutcome.Unavailable(LocalServiceProblem.INVALID_INPUT)
                val nowIso = UtcInstant(Clock.System.now()).canonicalString()
                val values = buildList {
                    add(LocalScalarInput(LocalField.SESSION_ID, sessionId))
                    add(LocalScalarInput(LocalField.EXPECTED_REVISION, expectedRev))
                    if (!isApprove) {
                        modalForm.initialScalar(LocalField.SOURCE_ID)?.let { prevNote ->
                            add(LocalScalarInput(LocalField.SOURCE_ID, prevNote))
                        }
                    }
                    add(LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())))
                    add(LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(nowIso)))
                    add(LocalScalarInput(LocalField.REASON, LocalScalarValue.Text(reason)))
                }
                executeDrawerCommand(
                    workflows = session.workflows,
                    intent = LocalCommandIntent(
                        operationId = OperationId.random(),
                        action = if (isApprove) LocalAction.CASH_REVIEW_CLOSE else LocalAction.CASH_ADD_CLOSE_NOTE,
                        formVersion = modalForm.version,
                        reference = activeClosedModal.reference,
                        values = values,
                    ),
                )
            },
            onSaved = {
                closedShiftModal = null
                onRefreshAfterMutation(
                    if (isApprove) {
                        posLocalText(
                            Res.string.pos_w16_drawer_approve_close_saved_en,
                            Res.string.pos_w16_drawer_approve_close_saved_ar,
                        )
                    } else {
                        posLocalText(
                            Res.string.pos_w17_drawer_add_note_saved_en,
                            Res.string.pos_w17_drawer_add_note_saved_ar,
                        )
                    },
                )
            },
            onPendingRecovery = { prob ->
                closedShiftModal = null
                onMutationRecovery(prob)
            },
        )
    }

    // 1-screen modal: Count & Accept Safe Float (CASH_RECEIVE_SAFE_FLOAT)
    val activeReceiveFloatForm = receiveFloatModalForm
    if (activeReceiveFloatForm != null) {
        DrawerReceiveFloatModal(
            runtime = runtime,
            token = token,
            form = activeReceiveFloatForm,
            currency = branchCurrency,
            enabled = controlsEnabled,
            onDismiss = { receiveFloatModalForm = null },
            onSaved = {
                receiveFloatModalForm = null
                onRefreshAfterMutation(
                    posLocalText(
                        Res.string.pos_w17_drawer_accept_float_saved_en,
                        Res.string.pos_w17_drawer_accept_float_saved_ar,
                    ),
                )
            },
            onPendingRecovery = { prob ->
                receiveFloatModalForm = null
                onMutationRecovery(prob)
            },
        )
    }

    // 1-screen modal: Receive Safe Transfer (CASH_RECEIVE_SAFE)
    if (receiveSafeModalOpen) {
        DrawerReceiveSafeTransferModal(
            runtime = runtime,
            token = token,
            pendingTransfers = pendingTransferRecords,
            enabled = controlsEnabled,
            onDismiss = { receiveSafeModalOpen = false },
            onSaved = {
                receiveSafeModalOpen = false
                onRefreshAfterMutation(
                    posLocalText(
                        Res.string.pos_w17_drawer_receive_safe_saved_en,
                        Res.string.pos_w17_drawer_receive_safe_saved_ar,
                    ),
                )
            },
            onPendingRecovery = { prob ->
                receiveSafeModalOpen = false
                onMutationRecovery(prob)
            },
        )
    }

    // 1-screen modal: Issue Float from Safe (CASH_ISSUE_SAFE_FLOAT)
    if (issueFloatModalOpen) {
        DrawerIssueSafeFloatModal(
            runtime = runtime,
            token = token,
            safes = safesSnapshot.safes,
            safeDetails = safesSnapshot.safeDetails,
            activeShift = activeShift,
            knownCashSessions = knownCashSessions,
            defaultDrawerLabel = defaultDrawerLabel,
            currency = branchCurrency,
            enabled = controlsEnabled,
            onInspectSafe = ::inspectSafeByRef,
            onDismiss = { issueFloatModalOpen = false },
            onSaved = {
                issueFloatModalOpen = false
                onRefreshAfterMutation(
                    posLocalText(
                        Res.string.pos_w17_drawer_issue_float_saved_en,
                        Res.string.pos_w17_drawer_issue_float_saved_ar,
                    ),
                )
            },
            onPendingRecovery = { prob ->
                issueFloatModalOpen = false
                onMutationRecovery(prob)
            },
        )
    }

    // 1-screen modal: Recall Unaccepted Float (CASH_RECALL_SAFE_FLOAT)
    val activeRecallForm = recallFloatModalForm
    if (activeRecallForm != null) {
        DrawerSimpleNameModal(
            title = posText(Res.string.pos_w17_drawer_recall_float_cta_en, Res.string.pos_w17_drawer_recall_float_cta_ar),
            fieldLabel = posText(Res.string.pos_w16_drawer_note_label_en, Res.string.pos_w16_drawer_note_label_ar),
            placeholder = posText(Res.string.pos_w17_drawer_recall_reason_placeholder_en, Res.string.pos_w17_drawer_recall_reason_placeholder_ar),
            noticeCode = "POS-CSH-026",
            enabled = controlsEnabled,
            onDismiss = { recallFloatModalForm = null },
            onSubmit = { reason ->
                val session = runtime.localSessionFor(token)
                    ?: return@DrawerSimpleNameModal DrawerCommandOutcome.Unavailable(LocalServiceProblem.SESSION_ENDED)
                val transferId = activeRecallForm.initialScalar(LocalField.TRANSFER_ID)
                    ?: return@DrawerSimpleNameModal DrawerCommandOutcome.Unavailable(LocalServiceProblem.INVALID_INPUT)
                val sourceRev = activeRecallForm.initialScalar(LocalField.EXPECTED_SOURCE_REVISION)
                    ?: return@DrawerSimpleNameModal DrawerCommandOutcome.Unavailable(LocalServiceProblem.INVALID_INPUT)
                val expectedRev = activeRecallForm.initialScalar(LocalField.EXPECTED_REVISION)
                    ?: return@DrawerSimpleNameModal DrawerCommandOutcome.Unavailable(LocalServiceProblem.INVALID_INPUT)
                val nowIso = UtcInstant(Clock.System.now()).canonicalString()
                executeDrawerCommand(
                    workflows = session.workflows,
                    intent = LocalCommandIntent(
                        operationId = OperationId.random(),
                        action = LocalAction.CASH_RECALL_SAFE_FLOAT,
                        formVersion = activeRecallForm.version,
                        reference = null,
                        values = listOf(
                            LocalScalarInput(LocalField.TRANSFER_ID, transferId),
                            LocalScalarInput(LocalField.EXPECTED_SOURCE_REVISION, sourceRev),
                            LocalScalarInput(LocalField.EXPECTED_REVISION, expectedRev),
                            LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                            LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(nowIso)),
                            LocalScalarInput(LocalField.REASON, LocalScalarValue.Text(reason)),
                        ),
                    ),
                )
            },
            onSaved = {
                recallFloatModalForm = null
                onRefreshAfterMutation(
                    posLocalText(
                        Res.string.pos_w17_drawer_recall_float_saved_en,
                        Res.string.pos_w17_drawer_recall_float_saved_ar,
                    ),
                )
            },
            onPendingRecovery = { prob ->
                recallFloatModalForm = null
                onMutationRecovery(prob)
            },
        )
    }

    // 1-screen modal: Assign Cash Handler (CUSTODIAN_CONFIGURE)
    if (assignHandlerModalOpen && custodianConfigureForm != null) {
        DrawerAssignCashHandlerModal(
            runtime = runtime,
            token = token,
            form = custodianConfigureForm,
            enabled = controlsEnabled,
            onDismiss = { assignHandlerModalOpen = false },
            onSaved = {
                assignHandlerModalOpen = false
                onRefreshAfterMutation(
                    posLocalText(
                        Res.string.pos_w17_drawer_assign_handler_saved_en,
                        Res.string.pos_w17_drawer_assign_handler_saved_ar,
                    ),
                )
            },
            onPendingRecovery = { prob ->
                assignHandlerModalOpen = false
                onMutationRecovery(prob)
            },
        )
    }

    // 1-screen modal: Container Deposits (DEPOSIT_COLLECT / DEPOSIT_RETURN)
    val activeDepositForm = depositModalForm
    if (activeDepositForm != null) {
        DrawerContainerDepositModal(
            runtime = runtime,
            token = token,
            form = activeDepositForm,
            activeShift = activeShift,
            enabled = controlsEnabled,
            onDismiss = { depositModalForm = null },
            onSaved = {
                depositModalForm = null
                onRefreshAfterMutation(
                    posLocalText(
                        Res.string.pos_w17_drawer_deposit_saved_en,
                        Res.string.pos_w17_drawer_deposit_saved_ar,
                    ),
                )
            },
            onPendingRecovery = { prob ->
                depositModalForm = null
                onMutationRecovery(prob)
            },
        )
    }
}

@Composable
private fun PendingFloatsToAcceptCard(
    receiveFloatForms: List<LocalActionForm>,
    floatRecords: List<LocalRecord>,
    language: AppLanguage,
    enabled: Boolean,
    onAccept: (LocalActionForm) -> Unit,
) {
    val tokens = LocalUkkeraTokens.current
    PosCard(
        padding = PaddingValues(18.dp),
        modifier = Modifier.testTag("drawer-pending-floats-card"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = tokens.status.info.surface,
                shape = CircleShape,
                border = BorderStroke(1.dp, tokens.status.info.border),
            ) {
                PosIcon(
                    glyph = Glyph.WALLET,
                    tint = tokens.status.info.main,
                    modifier = Modifier.padding(10.dp).size(20.dp),
                )
            }
            CardHeading(
                title = posText(
                    Res.string.pos_w17_drawer_pending_floats_title_en,
                    Res.string.pos_w17_drawer_pending_floats_title_ar,
                ),
                subtitle = posText(
                    Res.string.pos_w17_drawer_pending_floats_sub_en,
                    Res.string.pos_w17_drawer_pending_floats_sub_ar,
                ),
                modifier = Modifier.weight(1f),
            )
        }
        receiveFloatForms.forEach { form ->
            val transferId = (form.initialScalar(LocalField.TRANSFER_ID) as? LocalScalarValue.Identifier)?.value
            val matchedRecord = floatRecords.firstOrNull { it.reference.id == transferId }
            val sentAmount = matchedRecord?.valueByEnglishLabel("Amount")?.english?.trim()
                ?.let { formatLocalizedMoneyText(it, language) }
            HorizontalDivider(color = tokens.border.subtle)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = posText(
                            Res.string.pos_w17_drawer_float_expected_label_en,
                            Res.string.pos_w17_drawer_float_expected_label_ar,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.text.secondary,
                    )
                    Text(
                        text = sentAmount ?: "—",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFeatureSettings = "tnum",
                            fontWeight = FontWeight.Bold,
                        ),
                        color = tokens.text.primary,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    transferId?.let { tid ->
                        PosInfoDetailsButton(
                            title = posText(Res.string.pos_w18_drawer_tech_details_transfer_title_en, Res.string.pos_w18_drawer_tech_details_transfer_title_ar),
                            subtitle = posText(Res.string.pos_w18_drawer_tech_details_sub_en, Res.string.pos_w18_drawer_tech_details_sub_ar),
                            entries = listOf(
                                PosTechnicalDetailEntry(
                                    label = posText(Res.string.pos_w18_drawer_tech_transfer_id_en, Res.string.pos_w18_drawer_tech_transfer_id_ar),
                                    value = tid.value,
                                ),
                            ),
                            closeLabel = copy(Copy.CLOSE),
                            copyLabel = posText(Res.string.pos_w18_drawer_copy_en, Res.string.pos_w18_drawer_copy_ar),
                            copiedLabel = posText(Res.string.pos_w18_drawer_copied_en, Res.string.pos_w18_drawer_copied_ar),
                            testTag = "drawer-pending-float-info-${tid.value}",
                        )
                    }
                    PosPrimaryButton(
                        text = posText(
                            Res.string.pos_w17_drawer_accept_float_cta_en,
                            Res.string.pos_w17_drawer_accept_float_cta_ar,
                        ),
                        glyph = Glyph.CHECK_CIRCLE,
                        enabled = enabled,
                        onClick = { onAccept(form) },
                    )
                }
            }
        }
    }
}

@Composable
private fun OpenShiftHeroCard(
    shift: DrawerShiftSummary,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUkkeraTokens.current
    val language = LocalAppLanguage.current
    val localOffsetMinutes = remember { resolveLocalBranchUtcOffsetMinutes() }
    PosCard(
        padding = PaddingValues(if (compact) 18.dp else 22.dp),
        modifier = modifier.testTag("drawer-open-shift-hero"),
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
                        text = localizeDrawerName(shift.drawerLabel, language),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = tokens.text.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    shift.businessDate?.let { date ->
                        Text(
                            text = formatDrawerDateOrTimestamp(date, language, localOffsetMinutes),
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.text.secondary,
                        )
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPill(
                    text = posText(
                        Res.string.pos_w16_drawer_status_open_en,
                        Res.string.pos_w16_drawer_status_open_ar,
                    ),
                )
                PosInfoDetailsButton(
                    title = posText(Res.string.pos_w18_drawer_tech_details_title_en, Res.string.pos_w18_drawer_tech_details_title_ar),
                    subtitle = posText(Res.string.pos_w18_drawer_tech_details_sub_en, Res.string.pos_w18_drawer_tech_details_sub_ar),
                    entries = buildList {
                        add(
                            PosTechnicalDetailEntry(
                                label = posText(Res.string.pos_w18_drawer_tech_session_id_en, Res.string.pos_w18_drawer_tech_session_id_ar),
                                value = shift.record.reference.id.value,
                            ),
                        )
                        shift.drawerId?.takeIf { it.isNotBlank() }?.let { did ->
                            add(
                                PosTechnicalDetailEntry(
                                    label = posText(Res.string.pos_w18_drawer_tech_drawer_id_en, Res.string.pos_w18_drawer_tech_drawer_id_ar),
                                    value = did,
                                ),
                            )
                        }
                        shift.record.reference.revision?.let { rev ->
                            add(
                                PosTechnicalDetailEntry(
                                    label = posText(Res.string.pos_w18_drawer_tech_revision_en, Res.string.pos_w18_drawer_tech_revision_ar),
                                    value = language.digits(rev.value.toString()),
                                ),
                            )
                        }
                    },
                    closeLabel = copy(Copy.CLOSE),
                    copyLabel = posText(Res.string.pos_w18_drawer_copy_en, Res.string.pos_w18_drawer_copy_ar),
                    copiedLabel = posText(Res.string.pos_w18_drawer_copied_en, Res.string.pos_w18_drawer_copied_ar),
                    testTag = "drawer-open-shift-info-btn",
                )
            }
        }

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
                        ) to formatDrawerDateOrTimestamp(it, language, localOffsetMinutes),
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
    val anchorId: String? = null,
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
                    anchorId = TrainingAnchorIds.DRAWER_ACTION_POP,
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
                    anchorId = TrainingAnchorIds.DRAWER_ACTION_CASH_IN,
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
                    anchorId = TrainingAnchorIds.DRAWER_ACTION_CASH_OUT,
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
                    anchorId = TrainingAnchorIds.DRAWER_ACTION_CLOSE,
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
            .testTag(spec.tag)
            .let { base -> if (spec.anchorId != null) base.spotlightAnchor(spec.anchorId) else base },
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

@Composable
private fun DrawersOverviewCard(
    drawers: List<LocalRecord>,
    activeShift: DrawerShiftSummary?,
    defaultDrawerLabel: String,
    language: AppLanguage,
    canAddDrawer: Boolean,
    enabled: Boolean,
    onAddDrawer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUkkeraTokens.current
    PosCard(padding = PaddingValues(18.dp), modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = posText(
                    Res.string.pos_w17_drawer_counter_drawers_title_en,
                    Res.string.pos_w17_drawer_counter_drawers_title_ar,
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = tokens.text.primary,
                modifier = Modifier.weight(1f),
            )
            if (canAddDrawer) {
                PosSecondaryButton(
                    text = posText(
                        Res.string.pos_w16_drawer_add_drawer_cta_en,
                        Res.string.pos_w16_drawer_add_drawer_cta_ar,
                    ),
                    glyph = Glyph.PLUS,
                    enabled = enabled,
                    onClick = onAddDrawer,
                )
            }
        }

        data class DrawerRowDisplay(
            val id: String?,
            val revision: String?,
            val label: String,
            val status: String,
            val caution: Boolean,
        )
        val itemsToDisplay = buildList {
            drawers.forEach { rec ->
                val title = sanitizeDrawerDisplayLabel(language.text(rec.title), defaultDrawerLabel)
                val statusText = rec.status?.let { humanizeRecordStatus(language.text(it), language).label }
                    ?: posText(Res.string.pos_w17_drawer_safe_status_ready_en, Res.string.pos_w17_drawer_safe_status_ready_ar)
                val unavailable = rec.status?.english?.contains("Unavailable", ignoreCase = true) == true
                add(
                    DrawerRowDisplay(
                        id = rec.reference.id.value,
                        revision = rec.reference.revision?.value?.toString()?.let { language.digits(it) },
                        label = title,
                        status = statusText,
                        caution = unavailable,
                    ),
                )
            }
            if (isEmpty() && activeShift != null) {
                val statusLabel = if (activeShift.statusCode == "CLOSING") {
                    posText(Res.string.pos_w16_drawer_status_closing_en, Res.string.pos_w16_drawer_status_closing_ar)
                } else {
                    posText(Res.string.pos_w16_drawer_status_open_en, Res.string.pos_w16_drawer_status_open_ar)
                }
                add(
                    DrawerRowDisplay(
                        id = activeShift.drawerId,
                        revision = null,
                        label = activeShift.drawerLabel,
                        status = statusLabel,
                        caution = activeShift.statusCode == "CLOSING",
                    ),
                )
            }
        }

        if (itemsToDisplay.isEmpty()) {
            Text(
                text = posText(
                    Res.string.pos_w17_drawer_counter_drawers_empty_en,
                    Res.string.pos_w17_drawer_counter_drawers_empty_ar,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.text.secondary,
            )
        } else {
            itemsToDisplay.forEach { rowItem ->
                HorizontalDivider(color = tokens.border.subtle)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PosIcon(Glyph.WALLET, tint = tokens.brand.action, size = 18.dp)
                        Text(
                            text = rowItem.label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            color = tokens.text.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill(text = rowItem.status, caution = rowItem.caution)
                        rowItem.id?.takeIf { it.isNotBlank() }?.let { did ->
                            PosInfoDetailsButton(
                                title = posText(Res.string.pos_w18_drawer_tech_details_drawer_title_en, Res.string.pos_w18_drawer_tech_details_drawer_title_ar),
                                subtitle = posText(Res.string.pos_w18_drawer_tech_details_sub_en, Res.string.pos_w18_drawer_tech_details_sub_ar),
                                entries = buildList {
                                    add(
                                        PosTechnicalDetailEntry(
                                            label = posText(Res.string.pos_w18_drawer_tech_drawer_id_en, Res.string.pos_w18_drawer_tech_drawer_id_ar),
                                            value = did,
                                        ),
                                    )
                                    rowItem.revision?.let { rev ->
                                        add(
                                            PosTechnicalDetailEntry(
                                                label = posText(Res.string.pos_w18_drawer_tech_revision_en, Res.string.pos_w18_drawer_tech_revision_ar),
                                                value = rev,
                                            ),
                                        )
                                    }
                                },
                                closeLabel = copy(Copy.CLOSE),
                                copyLabel = posText(Res.string.pos_w18_drawer_copy_en, Res.string.pos_w18_drawer_copy_ar),
                                copiedLabel = posText(Res.string.pos_w18_drawer_copied_en, Res.string.pos_w18_drawer_copied_ar),
                                testTag = "drawer-overview-info-$did",
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SafesOverviewCard(
    safes: List<LocalRecord>,
    safeDetails: Map<DomainId, LoadedSafeDetail>,
    language: AppLanguage,
    canAddSafe: Boolean,
    enabled: Boolean,
    onInspectSafe: (LocalRecordReference) -> Unit,
    onAddSafe: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUkkeraTokens.current
    val fallbackSafeName = defaultLabelForSafe()
    PosCard(padding = PaddingValues(18.dp), modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = posText(
                    Res.string.pos_w17_drawer_branch_safes_title_en,
                    Res.string.pos_w17_drawer_branch_safes_title_ar,
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = tokens.text.primary,
                modifier = Modifier.weight(1f),
            )
            if (canAddSafe) {
                PosSecondaryButton(
                    text = posText(
                        Res.string.pos_w16_drawer_add_safe_cta_en,
                        Res.string.pos_w16_drawer_add_safe_cta_ar,
                    ),
                    glyph = Glyph.PLUS,
                    enabled = enabled,
                    onClick = onAddSafe,
                )
            }
        }

        if (safes.isEmpty()) {
            Text(
                text = posText(
                    Res.string.pos_w17_drawer_branch_safes_empty_en,
                    Res.string.pos_w17_drawer_branch_safes_empty_ar,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.text.secondary,
            )
        } else {
            safes.forEach { rec ->
                val detail = safeDetails[rec.reference.id]
                val safeLabel = sanitizeDrawerDisplayLabel(language.text(rec.title), fallbackSafeName)
                val balanceRaw = (detail?.availableRaw ?: detail?.receivedRaw)
                    ?.let { formatLocalizedMoneyText(it, language) }
                HorizontalDivider(color = tokens.border.subtle)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PosIcon(Glyph.LOCK, tint = tokens.brand.action, size = 18.dp)
                            Text(
                                text = safeLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                                color = tokens.text.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (balanceRaw != null) {
                            Text(
                                text = "${posText(Res.string.pos_w17_drawer_safe_balance_label_en, Res.string.pos_w17_drawer_safe_balance_label_ar)}: $balanceRaw",
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = tokens.text.secondary,
                            )
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (balanceRaw == null) {
                            PosChip(
                                selected = false,
                                enabled = enabled,
                                onClick = { onInspectSafe(rec.reference) },
                                label = posText(
                                    Res.string.pos_w17_drawer_safe_inspect_cta_en,
                                    Res.string.pos_w17_drawer_safe_inspect_cta_ar,
                                ),
                            )
                        }
                        StatusPill(
                            text = posText(
                                Res.string.pos_w17_drawer_safe_status_ready_en,
                                Res.string.pos_w17_drawer_safe_status_ready_ar,
                            ),
                        )
                        PosInfoDetailsButton(
                            title = posText(Res.string.pos_w18_drawer_tech_details_safe_title_en, Res.string.pos_w18_drawer_tech_details_safe_title_ar),
                            subtitle = posText(Res.string.pos_w18_drawer_tech_details_sub_en, Res.string.pos_w18_drawer_tech_details_sub_ar),
                            entries = buildList {
                                add(
                                    PosTechnicalDetailEntry(
                                        label = posText(Res.string.pos_w18_drawer_tech_safe_id_en, Res.string.pos_w18_drawer_tech_safe_id_ar),
                                        value = rec.reference.id.value,
                                    ),
                                )
                                rec.reference.revision?.let { rev ->
                                    add(
                                        PosTechnicalDetailEntry(
                                            label = posText(Res.string.pos_w18_drawer_tech_revision_en, Res.string.pos_w18_drawer_tech_revision_ar),
                                            value = language.digits(rev.value.toString()),
                                        ),
                                    )
                                }
                            },
                            closeLabel = copy(Copy.CLOSE),
                            copyLabel = posText(Res.string.pos_w18_drawer_copy_en, Res.string.pos_w18_drawer_copy_ar),
                            copiedLabel = posText(Res.string.pos_w18_drawer_copied_en, Res.string.pos_w18_drawer_copied_ar),
                            testTag = "drawer-safe-info-${rec.reference.id.value}",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SafesAndSetupActionGrid(
    compact: Boolean,
    enabled: Boolean,
    canDropToSafe: Boolean,
    showDropHint: Boolean,
    canReceiveSafe: Boolean,
    canIssueFloat: Boolean,
    canReceiveFloat: Boolean,
    canRecallFloat: Boolean,
    canAssignHandler: Boolean,
    canDepositCollect: Boolean,
    canDepositReturn: Boolean,
    onDropToSafe: () -> Unit,
    onReceiveSafe: () -> Unit,
    onIssueFloat: () -> Unit,
    onReceiveFloat: () -> Unit,
    onRecallFloat: () -> Unit,
    onAssignHandler: () -> Unit,
    onDepositCollect: () -> Unit,
    onDepositReturn: () -> Unit,
) {
    val tokens = LocalUkkeraTokens.current
    val tiles = buildList {
        if (canDropToSafe) {
            add(
                DrawerActionTileSpec(
                    tag = "drawer-safe-action-drop",
                    title = posText(Res.string.pos_w16_drawer_drop_safe_cta_en, Res.string.pos_w16_drawer_drop_safe_cta_ar),
                    subtitle = posText(Res.string.pos_w16_drawer_drop_safe_sub_en, Res.string.pos_w16_drawer_drop_safe_sub_ar),
                    glyph = Glyph.UPLOAD,
                    iconBg = tokens.brand.container,
                    iconTint = tokens.brand.action,
                    borderColor = tokens.border.default,
                    enabled = enabled,
                    onClick = onDropToSafe,
                ),
            )
        }
        if (canReceiveSafe) {
            add(
                DrawerActionTileSpec(
                    tag = "drawer-safe-action-receive",
                    title = posText(Res.string.pos_w17_drawer_receive_safe_cta_en, Res.string.pos_w17_drawer_receive_safe_cta_ar),
                    subtitle = posText(Res.string.pos_w17_drawer_receive_safe_sub_en, Res.string.pos_w17_drawer_receive_safe_sub_ar),
                    glyph = Glyph.CHECK_CIRCLE,
                    iconBg = tokens.status.success.surface,
                    iconTint = tokens.status.success.main,
                    borderColor = tokens.border.default,
                    enabled = enabled,
                    onClick = onReceiveSafe,
                ),
            )
        }
        if (canIssueFloat) {
            add(
                DrawerActionTileSpec(
                    tag = "drawer-safe-action-issue-float",
                    title = posText(Res.string.pos_w17_drawer_issue_float_cta_en, Res.string.pos_w17_drawer_issue_float_cta_ar),
                    subtitle = posText(Res.string.pos_w17_drawer_issue_float_sub_en, Res.string.pos_w17_drawer_issue_float_sub_ar),
                    glyph = Glyph.WALLET,
                    iconBg = tokens.status.info.surface,
                    iconTint = tokens.status.info.main,
                    borderColor = tokens.border.default,
                    enabled = enabled,
                    onClick = onIssueFloat,
                ),
            )
        }
        if (canReceiveFloat) {
            add(
                DrawerActionTileSpec(
                    tag = "drawer-safe-action-receive-float",
                    title = posText(Res.string.pos_w17_drawer_accept_float_cta_en, Res.string.pos_w17_drawer_accept_float_cta_ar),
                    subtitle = posText(Res.string.pos_w17_drawer_pending_floats_sub_en, Res.string.pos_w17_drawer_pending_floats_sub_ar),
                    glyph = Glyph.PLUS,
                    iconBg = tokens.status.success.surface,
                    iconTint = tokens.status.success.main,
                    borderColor = tokens.border.default,
                    enabled = enabled,
                    onClick = onReceiveFloat,
                ),
            )
        }
        if (canRecallFloat) {
            add(
                DrawerActionTileSpec(
                    tag = "drawer-safe-action-recall-float",
                    title = posText(Res.string.pos_w17_drawer_recall_float_cta_en, Res.string.pos_w17_drawer_recall_float_cta_ar),
                    subtitle = posText(Res.string.pos_w17_drawer_recall_float_sub_en, Res.string.pos_w17_drawer_recall_float_sub_ar),
                    glyph = Glyph.BACK,
                    iconBg = tokens.status.warning.surface,
                    iconTint = tokens.status.warning.main,
                    borderColor = tokens.border.default,
                    enabled = enabled,
                    onClick = onRecallFloat,
                ),
            )
        }
        if (canAssignHandler) {
            add(
                DrawerActionTileSpec(
                    tag = "drawer-safe-action-assign-handler",
                    title = posText(Res.string.pos_w17_drawer_assign_handler_cta_en, Res.string.pos_w17_drawer_assign_handler_cta_ar),
                    subtitle = posText(Res.string.pos_w17_drawer_assign_handler_sub_en, Res.string.pos_w17_drawer_assign_handler_sub_ar),
                    glyph = Glyph.PERSON,
                    iconBg = tokens.brand.container,
                    iconTint = tokens.brand.action,
                    borderColor = tokens.border.default,
                    enabled = enabled,
                    onClick = onAssignHandler,
                ),
            )
        }
        if (canDepositCollect) {
            add(
                DrawerActionTileSpec(
                    tag = "drawer-safe-action-deposit-collect",
                    title = posText(Res.string.pos_w17_drawer_deposit_collect_cta_en, Res.string.pos_w17_drawer_deposit_collect_cta_ar),
                    subtitle = posText(Res.string.pos_w17_drawer_deposit_collect_sub_en, Res.string.pos_w17_drawer_deposit_collect_sub_ar),
                    glyph = Glyph.BOX,
                    iconBg = tokens.status.info.surface,
                    iconTint = tokens.status.info.main,
                    borderColor = tokens.border.default,
                    enabled = enabled,
                    onClick = onDepositCollect,
                ),
            )
        }
        if (canDepositReturn) {
            add(
                DrawerActionTileSpec(
                    tag = "drawer-safe-action-deposit-return",
                    title = posText(Res.string.pos_w17_drawer_deposit_return_cta_en, Res.string.pos_w17_drawer_deposit_return_cta_ar),
                    subtitle = posText(Res.string.pos_w17_drawer_deposit_return_sub_en, Res.string.pos_w17_drawer_deposit_return_sub_ar),
                    glyph = Glyph.REFRESH,
                    iconBg = tokens.status.warning.surface,
                    iconTint = tokens.status.warning.main,
                    borderColor = tokens.border.default,
                    enabled = enabled,
                    onClick = onDepositReturn,
                ),
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = posText(
                Res.string.pos_w17_drawer_transfers_floats_title_en,
                Res.string.pos_w17_drawer_transfers_floats_title_ar,
            ),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = tokens.text.primary,
        )
        if (showDropHint) {
            Notice(
                posText(
                    Res.string.pos_w17_drawer_drop_needs_open_shift_en,
                    Res.string.pos_w17_drawer_drop_needs_open_shift_ar,
                ),
                info = true,
            )
        }
        if (tiles.isNotEmpty()) {
            val columns = if (compact) 1 else minOf(tiles.size, 3)
            tiles.chunked(columns).forEach { rowTiles ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    rowTiles.forEach { spec ->
                        DrawerActionTile(spec = spec, modifier = Modifier.weight(1f))
                    }
                    repeat(columns - rowTiles.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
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
    // Key on shift ID (not revision) so background revision refreshes never wipe mid-typing input.
    var countedInput by remember(shift.record.reference.id) { mutableStateOf(initialCounted) }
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
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPill(
                    text = posText(Res.string.pos_w16_drawer_status_closing_en, Res.string.pos_w16_drawer_status_closing_ar),
                    caution = true,
                )
                PosInfoDetailsButton(
                    title = posText(Res.string.pos_w18_drawer_tech_details_title_en, Res.string.pos_w18_drawer_tech_details_title_ar),
                    subtitle = posText(Res.string.pos_w18_drawer_tech_details_sub_en, Res.string.pos_w18_drawer_tech_details_sub_ar),
                    entries = buildList {
                        add(
                            PosTechnicalDetailEntry(
                                label = posText(Res.string.pos_w18_drawer_tech_session_id_en, Res.string.pos_w18_drawer_tech_session_id_ar),
                                value = shift.record.reference.id.value,
                            ),
                        )
                        shift.drawerId?.takeIf { it.isNotBlank() }?.let { did ->
                            add(
                                PosTechnicalDetailEntry(
                                    label = posText(Res.string.pos_w18_drawer_tech_drawer_id_en, Res.string.pos_w18_drawer_tech_drawer_id_ar),
                                    value = did,
                                ),
                            )
                        }
                        shift.record.reference.revision?.let { rev ->
                            add(
                                PosTechnicalDetailEntry(
                                    label = posText(Res.string.pos_w18_drawer_tech_revision_en, Res.string.pos_w18_drawer_tech_revision_ar),
                                    value = language.digits(rev.value.toString()),
                                ),
                            )
                        }
                    },
                    closeLabel = copy(Copy.CLOSE),
                    copyLabel = posText(Res.string.pos_w18_drawer_copy_en, Res.string.pos_w18_drawer_copy_ar),
                    copiedLabel = posText(Res.string.pos_w18_drawer_copied_en, Res.string.pos_w18_drawer_copied_ar),
                    testTag = "drawer-closing-shift-info-btn",
                )
            }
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
                    if (busy) return@PosPrimaryButton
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
                            val deliverChoices = deliverForm?.referenceChoices(LocalField.RECEIVING_CUSTODY_ID).orEmpty()
                            val chosenSafe = deliverChoices.firstOrNull { it.reference.id == selectedSafeId }
                                ?: deliverChoices.firstOrNull()
                            val deliverSessId = deliverForm?.initialScalar(LocalField.SESSION_ID)
                            val deliverExpRev = deliverForm?.initialScalar(LocalField.EXPECTED_REVISION)
                            val deliverCountId = deliverForm?.initialScalar(LocalField.CASH_COUNT_ID)
                            val deliverCountedVal = deliverForm?.initialScalar(LocalField.COUNTED_CASH)
                            val hasValidDeliverInputs = validatedRetainedMinor != null &&
                                deliverSessId != null &&
                                deliverExpRev != null &&
                                deliverCountId != null &&
                                deliverCountedVal != null

                            when (
                                resolveCloseShiftSubmitRoute(
                                    dropToSafe = dropToSafe,
                                    transferReceived = transferStatus == "RECEIVED",
                                    deliverForm = deliverForm,
                                    chosenSafe = chosenSafe,
                                    hasValidDeliverInputs = hasValidDeliverInputs,
                                    submitForm = submitForm,
                                )
                            ) {
                                CloseShiftSubmitRoute.ABORT_CLOSE_TO_SAFE_UNAVAILABLE -> {
                                    errorMessage = posLocalText(
                                        Res.string.pos_w19_drawer_close_to_safe_unavailable_en,
                                        Res.string.pos_w19_drawer_close_to_safe_unavailable_ar,
                                    )
                                    return@launch
                                }
                                CloseShiftSubmitRoute.DELIVER_TO_SAFE -> {
                                    val safeForm = deliverForm!!
                                    val safeChoice = chosenSafe!!
                                    val nowIso = UtcInstant(Clock.System.now()).canonicalString()
                                    when (
                                        val deliverOutcome = executeDrawerCommand(
                                            workflows = session.workflows,
                                            intent = LocalCommandIntent(
                                                operationId = OperationId.random(),
                                                action = LocalAction.CASH_DELIVER_COUNTED,
                                                formVersion = safeForm.version,
                                                reference = shift.record.reference,
                                                values = listOf(
                                                    LocalScalarInput(LocalField.SESSION_ID, deliverSessId!!),
                                                    LocalScalarInput(LocalField.EXPECTED_REVISION, deliverExpRev!!),
                                                    LocalScalarInput(LocalField.CASH_COUNT_ID, deliverCountId!!),
                                                    LocalScalarInput(LocalField.COUNTED_CASH, deliverCountedVal!!),
                                                    LocalScalarInput(LocalField.RETAINED_FLOAT, LocalScalarValue.Decimal(formatMoneyCanonical(validatedRetainedMinor!!, currency))),
                                                    LocalScalarInput(LocalField.TRANSFER_ID, LocalScalarValue.Identifier(DomainId.random())),
                                                    LocalScalarInput(LocalField.RECEIVING_CUSTODY_ID, LocalScalarValue.Reference(safeChoice.reference)),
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
                                CloseShiftSubmitRoute.SUBMIT_COUNTED -> {
                                    val safeSubmitForm = submitForm!!
                                    val varianceRequired = safeSubmitForm.fields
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
                                    val sessId = safeSubmitForm.initialScalar(LocalField.SESSION_ID)
                                    val expRev = safeSubmitForm.initialScalar(LocalField.EXPECTED_REVISION)
                                    val countId = safeSubmitForm.initialScalar(LocalField.CASH_COUNT_ID)
                                    val countedVal = safeSubmitForm.initialScalar(LocalField.COUNTED_CASH)
                                    val retainedVal = safeSubmitForm.initialScalar(LocalField.RETAINED_FLOAT)
                                    if (sessId == null || expRev == null || countId == null || countedVal == null || retainedVal == null) {
                                        errorMessage = localizedProblemText(LocalServiceProblem.INVALID_INPUT)
                                        return@launch
                                    }
                                    val transferRev = safeSubmitForm.initialScalar(LocalField.EXPECTED_TRANSFER_REVISION)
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
                                                formVersion = safeSubmitForm.version,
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
                                }
                                CloseShiftSubmitRoute.ABORT_NO_SUBMIT_FORM -> {
                                    errorMessage = posLocalText(
                                        Res.string.pos_w16_drawer_begin_close_failed_en,
                                        Res.string.pos_w16_drawer_begin_close_failed_ar,
                                    )
                                }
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
                        if (busy) return@PosSecondaryButton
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
    sessionRef: LocalRecordReference,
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
                    if (busy) return@PosPrimaryButton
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
    sessionRef: LocalRecordReference,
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
                    if (busy) return@PosPrimaryButton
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
            PosMoneyField(
                value = amountInput,
                onValueChange = {
                    amountInput = it
                    errorMessage = null
                },
                label = posText(
                    Res.string.pos_w16_drawer_amount_label_en,
                    Res.string.pos_w16_drawer_amount_label_ar,
                    language.currencyLabel(currency),
                ),
                currency = currency,
                enabled = enabled && !busy,
                quickAmountsMinor = quickCashPresetsMinor(currency),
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
private fun DrawerReceiveFloatModal(
    runtime: UkkeraRuntime,
    token: NavigationToken,
    form: LocalActionForm,
    currency: Currency,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    onPendingRecovery: (LocalServiceProblem?) -> Unit,
) {
    val language = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    var countedInput by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<LocalText?>(null) }

    PosModalSheet(
        visible = true,
        onDismissRequest = { if (!busy) onDismiss() },
        title = posText(Res.string.pos_w17_drawer_accept_float_title_en, Res.string.pos_w17_drawer_accept_float_title_ar),
        subtitle = posText(Res.string.pos_w17_drawer_accept_float_sub_en, Res.string.pos_w17_drawer_accept_float_sub_ar),
        maxDialogWidth = 480.dp,
        footer = {
            TextButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_w16_drawer_cancel_en, Res.string.pos_w16_drawer_cancel_ar), color = Muted)
            }
            PosPrimaryButton(
                text = posText(Res.string.pos_w17_drawer_accept_float_cta_en, Res.string.pos_w17_drawer_accept_float_cta_ar),
                glyph = Glyph.CHECK_CIRCLE,
                enabled = enabled && !busy,
                onClick = {
                    if (busy) return@PosPrimaryButton
                    val session = runtime.localSessionFor(token) ?: return@PosPrimaryButton
                    val minor = parseMoneyMinor(countedInput, currency)
                    if (minor == null || minor <= 0L) {
                        errorMessage = posLocalText(
                            Res.string.pos_w16_drawer_invalid_amount_en,
                            Res.string.pos_w16_drawer_invalid_amount_ar,
                        )
                        return@PosPrimaryButton
                    }
                    val transferId = form.initialScalar(LocalField.TRANSFER_ID) ?: return@PosPrimaryButton
                    val sourceRev = form.initialScalar(LocalField.EXPECTED_SOURCE_REVISION) ?: return@PosPrimaryButton
                    val expRev = form.initialScalar(LocalField.EXPECTED_REVISION) ?: return@PosPrimaryButton
                    busy = true
                    errorMessage = null
                    scope.launch {
                        try {
                            val nowIso = UtcInstant(Clock.System.now()).canonicalString()
                            val intent = LocalCommandIntent(
                                operationId = OperationId.random(),
                                action = LocalAction.CASH_RECEIVE_SAFE_FLOAT,
                                formVersion = form.version,
                                reference = null,
                                values = listOf(
                                    LocalScalarInput(LocalField.TRANSFER_ID, transferId),
                                    LocalScalarInput(LocalField.EXPECTED_SOURCE_REVISION, sourceRev),
                                    LocalScalarInput(LocalField.EXPECTED_REVISION, expRev),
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
            PosMoneyField(
                value = countedInput,
                onValueChange = {
                    countedInput = it
                    errorMessage = null
                },
                label = posText(
                    Res.string.pos_w16_drawer_counted_cash_label_en,
                    Res.string.pos_w16_drawer_counted_cash_label_ar,
                    language.currencyLabel(currency),
                ),
                currency = currency,
                enabled = enabled && !busy,
                quickAmountsMinor = quickCashPresetsMinor(currency),
            )
            errorMessage?.let { err ->
                Notice(
                    language.text(err),
                    caution = true,
                    code = "POS-CSH-025",
                    screen = "cash.drawer.modal.receivefloat",
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

@Composable
private fun DrawerSupportLookupIconButton(
    title: String,
    subtitle: String,
    fieldLabel: String,
    confirmLabel: String,
    enabled: Boolean,
    onApply: (String) -> Unit,
    initialValue: String = "",
    requireValidDomainId: Boolean = true,
    testTag: String? = null,
) {
    val tokens = LocalUkkeraTokens.current
    var modalOpen by remember { mutableStateOf(false) }
    var rawInput by remember(modalOpen) { mutableStateOf(initialValue) }
    var inputError by remember(modalOpen) { mutableStateOf<LocalText?>(null) }
    val language = LocalAppLanguage.current
    val desc = posText(Res.string.pos_w18_drawer_support_lookup_btn_en, Res.string.pos_w18_drawer_support_lookup_btn_ar)

    IconButton(
        onClick = { modalOpen = true },
        enabled = enabled,
        modifier = Modifier
            .touchTarget()
            .let { if (testTag != null) it.testTag(testTag) else it },
    ) {
        PosIcon(
            glyph = Glyph.INFO,
            description = desc,
            tint = if (enabled) tokens.text.secondary else tokens.text.disabled,
            size = 18.dp,
        )
    }

    if (modalOpen) {
        val trimmed = rawInput.trim()
        val parsedId = runCatching { DomainId(trimmed) }.getOrNull()
        val canSubmit = trimmed.isNotEmpty() && (!requireValidDomainId || parsedId != null)
        PosModalSheet(
            visible = true,
            onDismissRequest = { modalOpen = false },
            title = title,
            subtitle = subtitle,
            maxDialogWidth = 480.dp,
            footer = {
                TextButton(onClick = { modalOpen = false }, modifier = Modifier.touchTarget()) {
                    Text(posText(Res.string.pos_w16_drawer_cancel_en, Res.string.pos_w16_drawer_cancel_ar), color = Muted)
                }
                PosPrimaryButton(
                    text = confirmLabel,
                    glyph = Glyph.SEARCH,
                    enabled = enabled && canSubmit,
                    onClick = {
                        if (requireValidDomainId && parsedId == null) {
                            inputError = posLocalText(
                                Res.string.pos_w17_drawer_invalid_ref_en,
                                Res.string.pos_w17_drawer_invalid_ref_ar,
                            )
                            return@PosPrimaryButton
                        }
                        modalOpen = false
                        onApply(trimmed)
                    },
                )
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = rawInput,
                    onValueChange = {
                        rawInput = it
                        inputError = null
                    },
                    singleLine = true,
                    enabled = enabled,
                    isError = requireValidDomainId && trimmed.isNotEmpty() && parsedId == null,
                    shape = RoundedCornerShape(12.dp),
                    label = { Text(fieldLabel) },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        textDirection = TextDirection.Ltr,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                inputError?.let { err ->
                    Notice(language.text(err), caution = true, code = "POS-CSH-029", screen = "cash.drawer.support.lookup")
                }
            }
        }
    }
}

@Composable
private fun DrawerReceiveSafeTransferModal(
    runtime: UkkeraRuntime,
    token: NavigationToken,
    pendingTransfers: List<LocalRecord>,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    onPendingRecovery: (LocalServiceProblem?) -> Unit,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val scope = rememberCoroutineScope()
    val localOffsetMinutes = remember { resolveLocalBranchUtcOffsetMinutes() }

    var loadedTransferRecord by remember { mutableStateOf<LocalRecord?>(null) }
    var loadedReceiveForm by remember { mutableStateOf<LocalActionForm?>(null) }
    var selectedTransferRef by remember(pendingTransfers) {
        mutableStateOf(pendingTransfers.firstOrNull()?.reference)
    }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<LocalText?>(null) }

    fun loadTransfer(ref: LocalRecordReference) {
        if (busy) return
        val session = runtime.localSessionFor(token) ?: return
        selectedTransferRef = ref
        busy = true
        errorMessage = null
        scope.launch {
            try {
                val read = session.workflows.read(
                    LocalWorkflowQuery(
                        workflow = LocalWorkflow.CASH,
                        reference = ref,
                        cash = LocalCashUiQuery(section = LocalCashSection.TRANSFER, showCounts = false),
                    ),
                )
                when (read) {
                    is LocalReadResult.Available -> {
                        val rec = read.page.records.firstOrNull { it.reference.kind == LocalRecordKind.TRANSFER }
                        val form = read.page.forms.firstOrNull { it.action == LocalAction.CASH_RECEIVE_SAFE }
                        loadedTransferRecord = rec
                        loadedReceiveForm = form
                        if (rec == null) {
                            errorMessage = read.page.notice ?: posLocalText(
                                Res.string.pos_w17_drawer_receive_safe_empty_en,
                                Res.string.pos_w17_drawer_receive_safe_empty_ar,
                            )
                        }
                    }
                    is LocalReadResult.Unavailable -> {
                        errorMessage = localizedProblemText(read.problem)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(pendingTransfers) {
        if (loadedTransferRecord == null && pendingTransfers.isNotEmpty()) {
            loadTransfer(pendingTransfers.first().reference)
        }
    }

    val defaultTransferTitle = posText(
        Res.string.pos_w18_drawer_transfer_item_title_en,
        Res.string.pos_w18_drawer_transfer_item_title_ar,
    )
    val transferOptions = remember(pendingTransfers, loadedTransferRecord, language, defaultTransferTitle, localOffsetMinutes) {
        val merged = LinkedHashMap<DomainId, LocalRecord>()
        pendingTransfers.forEach { merged[it.reference.id] = it }
        loadedTransferRecord?.let { merged[it.reference.id] = it }
        merged.values.map { rec ->
            val amount = rec.valueByEnglishLabel("Amount")?.english?.trim()
                ?.let { formatLocalizedMoneyText(it, language) }
            val sentDate = rec.valueByEnglishLabel("Sent at")?.english?.trim()
                ?.takeUnless { it.isEmpty() || looksLikeRawUuid(it) }
            val title = amount ?: sanitizeDrawerDisplayLabel(language.text(rec.title), defaultTransferTitle)
            PosPickerOption(
                id = rec.reference.id.value,
                value = rec.reference,
                title = title,
                subtitle = sentDate?.let { formatDrawerDateOrTimestamp(it, language, localOffsetMinutes) },
                badge = rec.status?.let { humanizeRecordStatus(language.text(it), language).label },
            )
        }
    }
    val selectedTransferOption = remember(transferOptions, selectedTransferRef, language) {
        val ref = selectedTransferRef ?: return@remember null
        transferOptions.firstOrNull { it.value.id == ref.id }
            ?: PosPickerOption(
                id = ref.id.value,
                value = ref,
                title = posResolvedText(
                    language,
                    Res.string.pos_w18_drawer_selected_transfer_fallback_en,
                    Res.string.pos_w18_drawer_selected_transfer_fallback_ar,
                ),
            )
    }

    PosModalSheet(
        visible = true,
        onDismissRequest = { if (!busy) onDismiss() },
        title = posText(Res.string.pos_w17_drawer_receive_safe_cta_en, Res.string.pos_w17_drawer_receive_safe_cta_ar),
        subtitle = posText(Res.string.pos_w17_drawer_receive_safe_sub_en, Res.string.pos_w17_drawer_receive_safe_sub_ar),
        maxDialogWidth = 520.dp,
        footer = {
            TextButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_w16_drawer_cancel_en, Res.string.pos_w16_drawer_cancel_ar), color = Muted)
            }
            PosPrimaryButton(
                text = posText(Res.string.pos_w17_drawer_receive_safe_confirm_en, Res.string.pos_w17_drawer_receive_safe_confirm_ar),
                glyph = Glyph.CHECK_CIRCLE,
                enabled = enabled && !busy && loadedReceiveForm != null,
                onClick = {
                    if (busy) return@PosPrimaryButton
                    val session = runtime.localSessionFor(token) ?: return@PosPrimaryButton
                    val form = loadedReceiveForm ?: return@PosPrimaryButton
                    val transferId = form.initialScalar(LocalField.TRANSFER_ID) ?: return@PosPrimaryButton
                    val expRev = form.initialScalar(LocalField.EXPECTED_REVISION) ?: return@PosPrimaryButton
                    val sourceRev = form.initialScalar(LocalField.EXPECTED_SOURCE_REVISION) ?: return@PosPrimaryButton
                    val safeRev = form.initialScalar(LocalField.EXPECTED_SAFE_REVISION) ?: return@PosPrimaryButton
                    busy = true
                    errorMessage = null
                    scope.launch {
                        try {
                            val nowIso = UtcInstant(Clock.System.now()).canonicalString()
                            val intent = LocalCommandIntent(
                                operationId = OperationId.random(),
                                action = LocalAction.CASH_RECEIVE_SAFE,
                                formVersion = form.version,
                                reference = loadedTransferRecord?.reference,
                                values = listOf(
                                    LocalScalarInput(LocalField.TRANSFER_ID, transferId),
                                    LocalScalarInput(LocalField.EXPECTED_REVISION, expRev),
                                    LocalScalarInput(LocalField.EXPECTED_SOURCE_REVISION, sourceRev),
                                    LocalScalarInput(LocalField.EXPECTED_SAFE_REVISION, safeRev),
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
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PosSearchablePickerField(
                    selected = selectedTransferOption,
                    options = transferOptions,
                    onSelect = { opt ->
                        opt?.let { loadTransfer(it.value) }
                    },
                    label = posText(
                        Res.string.pos_w18_drawer_receive_safe_picker_label_en,
                        Res.string.pos_w18_drawer_receive_safe_picker_label_ar,
                    ),
                    placeholder = posText(
                        Res.string.pos_w18_drawer_receive_safe_picker_placeholder_en,
                        Res.string.pos_w18_drawer_receive_safe_picker_placeholder_ar,
                    ),
                    enabled = enabled && !busy,
                    testTag = "drawer-receive-safe-transfer-picker",
                    modifier = Modifier.weight(1f),
                )
                DrawerSupportLookupIconButton(
                    title = posText(
                        Res.string.pos_w18_drawer_support_lookup_title_en,
                        Res.string.pos_w18_drawer_support_lookup_title_ar,
                    ),
                    subtitle = posText(
                        Res.string.pos_w18_drawer_support_lookup_sub_en,
                        Res.string.pos_w18_drawer_support_lookup_sub_ar,
                    ),
                    fieldLabel = posText(
                        Res.string.pos_w17_drawer_receive_safe_lookup_label_en,
                        Res.string.pos_w17_drawer_receive_safe_lookup_label_ar,
                    ),
                    confirmLabel = posText(
                        Res.string.pos_w17_drawer_receive_safe_lookup_cta_en,
                        Res.string.pos_w17_drawer_receive_safe_lookup_cta_ar,
                    ),
                    enabled = enabled && !busy,
                    requireValidDomainId = true,
                    testTag = "drawer-receive-safe-support-lookup-btn",
                    onApply = { rawId ->
                        runCatching { DomainId(rawId) }.getOrNull()?.let { parsed ->
                            loadTransfer(LocalRecordReference(LocalRecordKind.TRANSFER, parsed))
                        }
                    },
                )
            }

            if (loadedTransferRecord != null) {
                val rec = loadedTransferRecord!!
                val amount = rec.valueByEnglishLabel("Amount")?.english?.trim()
                    ?.let { formatLocalizedMoneyText(it, language) }
                val sentDate = rec.valueByEnglishLabel("Sent at")?.english?.trim()
                    ?.takeUnless { it.isEmpty() || looksLikeRawUuid(it) }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = tokens.surface.sunken,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, tokens.border.subtle),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = amount ?: "—",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontFeatureSettings = "tnum",
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = tokens.text.primary,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                rec.status?.let { st ->
                                    StatusPill(
                                        text = humanizeRecordStatus(language.text(st), language).label,
                                        caution = st.english.equals("AWAITING_RECEIPT", ignoreCase = true),
                                    )
                                }
                                PosInfoDetailsButton(
                                    title = posText(Res.string.pos_w18_drawer_tech_details_transfer_title_en, Res.string.pos_w18_drawer_tech_details_transfer_title_ar),
                                    subtitle = posText(Res.string.pos_w18_drawer_tech_details_sub_en, Res.string.pos_w18_drawer_tech_details_sub_ar),
                                    entries = buildList {
                                        add(
                                            PosTechnicalDetailEntry(
                                                label = posText(Res.string.pos_w18_drawer_tech_transfer_id_en, Res.string.pos_w18_drawer_tech_transfer_id_ar),
                                                value = rec.reference.id.value,
                                            ),
                                        )
                                        rec.reference.revision?.let { rev ->
                                            add(
                                                PosTechnicalDetailEntry(
                                                    label = posText(Res.string.pos_w18_drawer_tech_revision_en, Res.string.pos_w18_drawer_tech_revision_ar),
                                                    value = language.digits(rev.value.toString()),
                                                ),
                                            )
                                        }
                                    },
                                    closeLabel = copy(Copy.CLOSE),
                                    copyLabel = posText(Res.string.pos_w18_drawer_copy_en, Res.string.pos_w18_drawer_copy_ar),
                                    copiedLabel = posText(Res.string.pos_w18_drawer_copied_en, Res.string.pos_w18_drawer_copied_ar),
                                    testTag = "drawer-receive-safe-transfer-info-btn",
                                )
                            }
                        }
                        sentDate?.let { date ->
                            Text(
                                text = formatDrawerDateOrTimestamp(date, language, localOffsetMinutes),
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.text.secondary,
                            )
                        }
                    }
                }
            } else if (transferOptions.isEmpty()) {
                Notice(
                    posText(
                        Res.string.pos_w17_drawer_receive_safe_empty_en,
                        Res.string.pos_w17_drawer_receive_safe_empty_ar,
                    ),
                    info = true,
                )
            }

            errorMessage?.let { err ->
                Notice(
                    language.text(err),
                    caution = true,
                    code = "POS-CSH-023",
                    screen = "cash.drawer.modal.receivesafe",
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DrawerIssueSafeFloatModal(
    runtime: UkkeraRuntime,
    token: NavigationToken,
    safes: List<LocalRecord>,
    safeDetails: Map<DomainId, LoadedSafeDetail>,
    activeShift: DrawerShiftSummary?,
    knownCashSessions: List<LocalRecord>,
    defaultDrawerLabel: String,
    currency: Currency,
    enabled: Boolean,
    onInspectSafe: (LocalRecordReference) -> Unit,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    onPendingRecovery: (LocalServiceProblem?) -> Unit,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val scope = rememberCoroutineScope()
    val localOffsetMinutes = remember { resolveLocalBranchUtcOffsetMinutes() }
    val fallbackSafeName = defaultLabelForSafe()

    val defaultSafeId = remember(safes, safeDetails) {
        safeDetails.entries.firstOrNull { it.value.issueFloatForm != null }?.key
            ?: safes.firstOrNull()?.reference?.id
    }
    var selectedSafeId by remember(defaultSafeId) { mutableStateOf(defaultSafeId) }
    var selectedTargetSessionId by remember(activeShift) {
        mutableStateOf(activeShift?.takeIf { it.statusCode == "OPEN" }?.record?.reference?.id)
    }
    var discoveredOpenShifts by remember { mutableStateOf<List<LocalRecord>>(emptyList()) }
    var amountInput by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<LocalText?>(null) }

    val activeDetail = selectedSafeId?.let { safeDetails[it] }
    val issueForm = activeDetail?.issueFloatForm

    LaunchedEffect(runtime, token) {
        val session = runtime.localSessionFor(token) ?: return@LaunchedEffect
        val cashRead = try {
            session.workflows.read(
                LocalWorkflowQuery(
                    workflow = LocalWorkflow.CASH,
                    cash = LocalCashUiQuery(section = LocalCashSection.MY_CASH, showCounts = false),
                ),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        }
        val records = (cashRead as? LocalReadResult.Available)?.page?.records
            ?.filter {
                it.reference.kind == LocalRecordKind.CASH_SESSION &&
                    it.status?.english?.trim()?.uppercase() == "OPEN"
            }
            .orEmpty()
        discoveredOpenShifts = records
    }

    val openShiftOptions = remember(activeShift, knownCashSessions, discoveredOpenShifts, issueForm, defaultDrawerLabel, language, localOffsetMinutes) {
        val openLabel = posResolvedText(language, Res.string.pos_w16_drawer_status_open_en, Res.string.pos_w16_drawer_status_open_ar)
        val merged = LinkedHashMap<DomainId, PosPickerOption<DomainId>>()
        if (activeShift != null && activeShift.statusCode == "OPEN") {
            val sub = listOfNotNull(
                activeShift.businessDate?.let { formatDrawerDateOrTimestamp(it, language, localOffsetMinutes) },
                activeShift.expectedRaw,
            ).joinToString(" · ").takeIf { it.isNotBlank() }
            merged[activeShift.record.reference.id] = PosPickerOption(
                id = activeShift.record.reference.id.value,
                value = activeShift.record.reference.id,
                title = sanitizeDrawerDisplayLabel(localizeDrawerName(activeShift.drawerLabel, language), defaultDrawerLabel),
                subtitle = sub,
                badge = openLabel,
            )
        }
        (knownCashSessions + discoveredOpenShifts)
            .filter { it.status?.english?.trim()?.uppercase() == "OPEN" }
            .forEach { rec ->
                if (rec.reference.id !in merged) {
                    val date = rec.valueByEnglishLabel("Branch business date", "Business date", "Date")?.english
                        ?.trim()?.takeUnless { it.isEmpty() || looksLikeRawUuid(it) }
                    val exp = rec.valueByEnglishLabel("Expected cash")?.english?.trim()
                        ?.let { formatLocalizedMoneyText(it, language) }
                    merged[rec.reference.id] = PosPickerOption(
                        id = rec.reference.id.value,
                        value = rec.reference.id,
                        title = sanitizeDrawerDisplayLabel(localizeDrawerName(language.text(rec.title), language), defaultDrawerLabel),
                        subtitle = listOfNotNull(
                            date?.let { formatDrawerDateOrTimestamp(it, language, localOffsetMinutes) },
                            exp,
                        ).joinToString(" · ").takeIf { it.isNotBlank() },
                        badge = openLabel,
                    )
                }
            }
        issueForm?.referenceChoices(LocalField.SESSION_ID).orEmpty().forEach { choice ->
            if (choice.reference.id !in merged) {
                merged[choice.reference.id] = PosPickerOption(
                    id = choice.reference.id.value,
                    value = choice.reference.id,
                    title = sanitizeDrawerDisplayLabel(language.text(choice.label), defaultDrawerLabel),
                    badge = openLabel,
                )
            }
        }
        merged.values.toList()
    }

    val selectedShiftOption = remember(openShiftOptions, selectedTargetSessionId, language) {
        val id = selectedTargetSessionId ?: return@remember null
        openShiftOptions.firstOrNull { it.value == id }
            ?: PosPickerOption(
                id = id.value,
                value = id,
                title = posResolvedText(
                    language,
                    Res.string.pos_w18_drawer_selected_shift_fallback_en,
                    Res.string.pos_w18_drawer_selected_shift_fallback_ar,
                ),
            )
    }

    PosModalSheet(
        visible = true,
        onDismissRequest = { if (!busy) onDismiss() },
        title = posText(Res.string.pos_w17_drawer_issue_float_cta_en, Res.string.pos_w17_drawer_issue_float_cta_ar),
        subtitle = posText(Res.string.pos_w17_drawer_issue_float_sub_en, Res.string.pos_w17_drawer_issue_float_sub_ar),
        maxDialogWidth = 520.dp,
        footer = {
            TextButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_w16_drawer_cancel_en, Res.string.pos_w16_drawer_cancel_ar), color = Muted)
            }
            PosPrimaryButton(
                text = posText(Res.string.pos_w17_drawer_issue_float_cta_en, Res.string.pos_w17_drawer_issue_float_cta_ar),
                glyph = Glyph.WALLET,
                enabled = enabled && !busy && issueForm != null && selectedTargetSessionId != null,
                onClick = {
                    if (busy) return@PosPrimaryButton
                    val session = runtime.localSessionFor(token) ?: return@PosPrimaryButton
                    val form = issueForm ?: return@PosPrimaryButton
                    val targetSessionId = selectedTargetSessionId
                    if (targetSessionId == null) {
                        errorMessage = posLocalText(
                            Res.string.pos_w17_drawer_invalid_ref_en,
                            Res.string.pos_w17_drawer_invalid_ref_ar,
                        )
                        return@PosPrimaryButton
                    }
                    val minor = parseMoneyMinor(amountInput, currency)
                    if (minor == null || minor <= 0L) {
                        errorMessage = posLocalText(
                            Res.string.pos_w16_drawer_invalid_amount_en,
                            Res.string.pos_w16_drawer_invalid_amount_ar,
                        )
                        return@PosPrimaryButton
                    }
                    val custodyId = form.initialScalar(LocalField.CUSTODY_ID) ?: return@PosPrimaryButton
                    val safeRev = form.initialScalar(LocalField.EXPECTED_SAFE_REVISION) ?: return@PosPrimaryButton
                    val expRev = form.initialScalar(LocalField.EXPECTED_REVISION) ?: return@PosPrimaryButton
                    busy = true
                    errorMessage = null
                    scope.launch {
                        try {
                            val nowIso = UtcInstant(Clock.System.now()).canonicalString()
                            val intent = LocalCommandIntent(
                                operationId = OperationId.random(),
                                action = LocalAction.CASH_ISSUE_SAFE_FLOAT,
                                formVersion = form.version,
                                reference = activeDetail.safeRecord.reference,
                                values = listOf(
                                    LocalScalarInput(LocalField.CUSTODY_ID, custodyId),
                                    LocalScalarInput(LocalField.EXPECTED_SAFE_REVISION, safeRev),
                                    LocalScalarInput(LocalField.EXPECTED_REVISION, expRev),
                                    LocalScalarInput(LocalField.SESSION_ID, LocalScalarValue.Identifier(targetSessionId)),
                                    LocalScalarInput(LocalField.TRANSFER_ID, LocalScalarValue.Identifier(DomainId.random())),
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
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (safes.isNotEmpty()) {
                Text(
                    text = posText(Res.string.pos_w16_drawer_select_safe_en, Res.string.pos_w16_drawer_select_safe_ar),
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.text.secondary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    safes.forEach { safeRec ->
                        val label = sanitizeDrawerDisplayLabel(language.text(safeRec.title), fallbackSafeName)
                        PosChip(
                            selected = safeRec.reference.id == selectedSafeId,
                            enabled = enabled && !busy,
                            onClick = {
                                selectedSafeId = safeRec.reference.id
                                errorMessage = null
                                if (safeRec.reference.id !in safeDetails) {
                                    onInspectSafe(safeRec.reference)
                                }
                            },
                            label = label,
                            leadingGlyph = Glyph.LOCK,
                        )
                    }
                }
            }

            if (issueForm == null) {
                Notice(
                    posText(
                        Res.string.pos_w17_drawer_issue_float_select_safe_first_en,
                        Res.string.pos_w17_drawer_issue_float_select_safe_first_ar,
                    ),
                    info = true,
                )
            } else {
                activeDetail.availableRaw?.let { avail ->
                    Text(
                        text = "${posText(Res.string.pos_w17_drawer_safe_balance_label_en, Res.string.pos_w17_drawer_safe_balance_label_ar)}: ${formatLocalizedMoneyText(avail, language)}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.text.primary,
                    )
                }
                PosMoneyField(
                    value = amountInput,
                    onValueChange = {
                        amountInput = it
                        errorMessage = null
                    },
                    label = posText(
                        Res.string.pos_w16_drawer_amount_label_en,
                        Res.string.pos_w16_drawer_amount_label_ar,
                        language.currencyLabel(currency),
                    ),
                    currency = currency,
                    enabled = enabled && !busy,
                    quickAmountsMinor = quickCashPresetsMinor(currency),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PosSearchablePickerField(
                        selected = selectedShiftOption,
                        options = openShiftOptions,
                        onSelect = { opt ->
                            selectedTargetSessionId = opt?.value
                            errorMessage = null
                        },
                        label = posText(
                            Res.string.pos_w18_drawer_issue_float_picker_label_en,
                            Res.string.pos_w18_drawer_issue_float_picker_label_ar,
                        ),
                        placeholder = posText(
                            Res.string.pos_w18_drawer_issue_float_picker_placeholder_en,
                            Res.string.pos_w18_drawer_issue_float_picker_placeholder_ar,
                        ),
                        supportingText = if (openShiftOptions.isEmpty()) {
                            posText(
                                Res.string.pos_w18_drawer_issue_float_picker_empty_en,
                                Res.string.pos_w18_drawer_issue_float_picker_empty_ar,
                            )
                        } else {
                            null
                        },
                        enabled = enabled && !busy,
                        testTag = "drawer-issue-float-shift-picker",
                        modifier = Modifier.weight(1f),
                    )
                    DrawerSupportLookupIconButton(
                        title = posText(
                            Res.string.pos_w18_drawer_support_lookup_title_en,
                            Res.string.pos_w18_drawer_support_lookup_title_ar,
                        ),
                        subtitle = posText(
                            Res.string.pos_w17_drawer_issue_float_session_hint_en,
                            Res.string.pos_w17_drawer_issue_float_session_hint_ar,
                        ),
                        fieldLabel = posText(
                            Res.string.pos_w17_drawer_issue_float_session_label_en,
                            Res.string.pos_w17_drawer_issue_float_session_label_ar,
                        ),
                        confirmLabel = posText(
                            Res.string.pos_w18_drawer_support_lookup_apply_en,
                            Res.string.pos_w18_drawer_support_lookup_apply_ar,
                        ),
                        enabled = enabled && !busy,
                        requireValidDomainId = true,
                        testTag = "drawer-issue-float-support-lookup-btn",
                        onApply = { rawId ->
                            runCatching { DomainId(rawId) }.getOrNull()?.let { parsed ->
                                selectedTargetSessionId = parsed
                                errorMessage = null
                            }
                        },
                    )
                }
            }

            errorMessage?.let { err ->
                Notice(
                    language.text(err),
                    caution = true,
                    code = "POS-CSH-024",
                    screen = "cash.drawer.modal.issuefloat",
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

@Composable
private fun DrawerAssignCashHandlerModal(
    runtime: UkkeraRuntime,
    token: NavigationToken,
    form: LocalActionForm,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    onPendingRecovery: (LocalServiceProblem?) -> Unit,
) {
    val language = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    val currentSession = runtime.localSessionFor(token)
    val currentActorId = currentSession?.display?.actorId
    val currentActorName = currentSession?.display?.actorName
    var useOwnAccount by remember { mutableStateOf(true) }
    var selectedEmployeeId by remember { mutableStateOf<DomainId?>(null) }
    var employeeOptions by remember { mutableStateOf<List<PosPickerOption<DomainId>>>(emptyList()) }
    var loadingEmployees by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<LocalText?>(null) }

    val fallbackEmployeeLabel = posText(
        Res.string.pos_w18_drawer_selected_employee_fallback_en,
        Res.string.pos_w18_drawer_selected_employee_fallback_ar,
    )
    val youBadge = posText(Res.string.pos_w18_drawer_employee_you_badge_en, Res.string.pos_w18_drawer_employee_you_badge_ar)
    val activeBadge = posText(Res.string.pos_w18_drawer_employee_active_badge_en, Res.string.pos_w18_drawer_employee_active_badge_ar)

    LaunchedEffect(runtime, token, form, language) {
        val session = runtime.localSessionFor(token) ?: return@LaunchedEffect
        loadingEmployees = true
        try {
            val merged = LinkedHashMap<DomainId, PosPickerOption<DomainId>>()
            val selfTitle = sanitizeDisplayTitle(currentActorName.orEmpty(), fallbackEmployeeLabel)
            merged[session.display.actorId] = PosPickerOption(
                id = session.display.actorId.value,
                value = session.display.actorId,
                title = selfTitle,
                badge = youBadge,
            )
            form.referenceChoices(LocalField.CUSTODIAN_ID).forEach { choice ->
                if (choice.reference.id !in merged) {
                    merged[choice.reference.id] = PosPickerOption(
                        id = choice.reference.id.value,
                        value = choice.reference.id,
                        title = sanitizeDrawerDisplayLabel(language.text(choice.label), fallbackEmployeeLabel),
                        badge = activeBadge,
                    )
                }
            }
            if (session.administration.configured) {
                val accountsRead = try {
                    session.administration.read(
                        LocalAdministrationQuery(directory = LocalAdministrationDirectory.ACCOUNTS, pageSize = 32),
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    null
                }
                val accounts = (accountsRead as? LocalAdministrationReadResult.Available)?.view?.accounts.orEmpty()
                accounts.filter { it.enabled }.forEach { acct ->
                    if (acct.actorId !in merged) {
                        val cleanLogin = sanitizeDisplayTitle(acct.login.value, fallbackEmployeeLabel)
                        merged[acct.actorId] = PosPickerOption(
                            id = acct.actorId.value,
                            value = acct.actorId,
                            title = cleanLogin,
                            badge = if (acct.actorId == session.display.actorId) youBadge else activeBadge,
                        )
                    }
                }
            }
            employeeOptions = merged.values.toList()
        } finally {
            loadingEmployees = false
        }
    }

    val selectedEmployeeOption = remember(employeeOptions, selectedEmployeeId, fallbackEmployeeLabel) {
        val id = selectedEmployeeId ?: return@remember null
        employeeOptions.firstOrNull { it.value == id }
            ?: PosPickerOption(
                id = id.value,
                value = id,
                title = fallbackEmployeeLabel,
            )
    }

    PosModalSheet(
        visible = true,
        onDismissRequest = { if (!busy) onDismiss() },
        title = posText(Res.string.pos_w17_drawer_assign_handler_title_en, Res.string.pos_w17_drawer_assign_handler_title_ar),
        subtitle = posText(Res.string.pos_w17_drawer_assign_handler_sub_en, Res.string.pos_w17_drawer_assign_handler_sub_ar),
        maxDialogWidth = 480.dp,
        footer = {
            TextButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_w16_drawer_cancel_en, Res.string.pos_w16_drawer_cancel_ar), color = Muted)
            }
            PosPrimaryButton(
                text = posText(Res.string.pos_w16_drawer_save_en, Res.string.pos_w16_drawer_save_ar),
                glyph = Glyph.CHECK,
                enabled = enabled && !busy && (useOwnAccount || selectedEmployeeId != null),
                onClick = {
                    if (busy) return@PosPrimaryButton
                    val session = runtime.localSessionFor(token) ?: return@PosPrimaryButton
                    val targetId = if (useOwnAccount) {
                        currentActorId ?: session.display.actorId
                    } else {
                        selectedEmployeeId
                    }
                    if (targetId == null) {
                        errorMessage = posLocalText(
                            Res.string.pos_w17_drawer_invalid_ref_en,
                            Res.string.pos_w17_drawer_invalid_ref_ar,
                        )
                        return@PosPrimaryButton
                    }
                    busy = true
                    errorMessage = null
                    scope.launch {
                        try {
                            val intent = LocalCommandIntent(
                                operationId = OperationId.random(),
                                action = LocalAction.CUSTODIAN_CONFIGURE,
                                formVersion = form.version,
                                reference = null,
                                values = listOf(
                                    LocalScalarInput(LocalField.CUSTODIAN_ID, LocalScalarValue.Identifier(targetId)),
                                ),
                            )
                            when (val outcome = executeDrawerCommand(session.workflows, intent)) {
                                is DrawerCommandOutcome.Applied -> onSaved()
                                is DrawerCommandOutcome.Rejected -> {
                                    errorMessage = outcome.message
                                    runtime.notifyPendingChanged()
                                }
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
            PosCheckboxRow(
                label = posText(
                    Res.string.pos_w17_drawer_assign_handler_me_en,
                    Res.string.pos_w17_drawer_assign_handler_me_ar,
                ),
                checked = useOwnAccount,
                onCheckedChange = {
                    useOwnAccount = it
                    errorMessage = null
                },
                enabled = enabled && !busy,
            )
            if (!useOwnAccount) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PosSearchablePickerField(
                        selected = selectedEmployeeOption,
                        options = employeeOptions,
                        onSelect = { opt ->
                            selectedEmployeeId = opt?.value
                            errorMessage = null
                        },
                        label = posText(
                            Res.string.pos_w18_drawer_assign_handler_picker_label_en,
                            Res.string.pos_w18_drawer_assign_handler_picker_label_ar,
                        ),
                        placeholder = posText(
                            Res.string.pos_w18_drawer_assign_handler_picker_placeholder_en,
                            Res.string.pos_w18_drawer_assign_handler_picker_placeholder_ar,
                        ),
                        loading = loadingEmployees,
                        enabled = enabled && !busy,
                        testTag = "drawer-assign-handler-employee-picker",
                        modifier = Modifier.weight(1f),
                    )
                    DrawerSupportLookupIconButton(
                        title = posText(
                            Res.string.pos_w18_drawer_support_lookup_title_en,
                            Res.string.pos_w18_drawer_support_lookup_title_ar,
                        ),
                        subtitle = posText(
                            Res.string.pos_w18_drawer_support_lookup_sub_en,
                            Res.string.pos_w18_drawer_support_lookup_sub_ar,
                        ),
                        fieldLabel = posText(
                            Res.string.pos_w17_drawer_assign_handler_field_en,
                            Res.string.pos_w17_drawer_assign_handler_field_ar,
                        ),
                        confirmLabel = posText(
                            Res.string.pos_w18_drawer_support_lookup_apply_en,
                            Res.string.pos_w18_drawer_support_lookup_apply_ar,
                        ),
                        enabled = enabled && !busy,
                        requireValidDomainId = true,
                        testTag = "drawer-assign-handler-support-lookup-btn",
                        onApply = { rawId ->
                            runCatching { DomainId(rawId) }.getOrNull()?.let { parsed ->
                                selectedEmployeeId = parsed
                                errorMessage = null
                            }
                        },
                    )
                }
            }
            errorMessage?.let { err ->
                Notice(
                    language.text(err),
                    caution = true,
                    code = "POS-CSH-027",
                    screen = "cash.drawer.modal.handler",
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

@Composable
private fun DrawerContainerDepositModal(
    runtime: UkkeraRuntime,
    token: NavigationToken,
    form: LocalActionForm,
    activeShift: DrawerShiftSummary?,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    onPendingRecovery: (LocalServiceProblem?) -> Unit,
) {
    val language = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    val isCollect = form.action == LocalAction.DEPOSIT_COLLECT
    val initialContainers = (form.initialScalar(LocalField.CONTAINERS) as? LocalScalarValue.Integer)?.value?.toString() ?: "1"
    var containersInput by remember(form) { mutableStateOf(initialContainers) }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<LocalText?>(null) }

    PosModalSheet(
        visible = true,
        onDismissRequest = { if (!busy) onDismiss() },
        title = if (isCollect) {
            posText(Res.string.pos_w17_drawer_deposit_collect_cta_en, Res.string.pos_w17_drawer_deposit_collect_cta_ar)
        } else {
            posText(Res.string.pos_w17_drawer_deposit_return_cta_en, Res.string.pos_w17_drawer_deposit_return_cta_ar)
        },
        subtitle = if (isCollect) {
            posText(Res.string.pos_w17_drawer_deposit_collect_sub_en, Res.string.pos_w17_drawer_deposit_collect_sub_ar)
        } else {
            posText(Res.string.pos_w17_drawer_deposit_return_sub_en, Res.string.pos_w17_drawer_deposit_return_sub_ar)
        },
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
                    if (busy) return@PosPrimaryButton
                    val session = runtime.localSessionFor(token) ?: return@PosPrimaryButton
                    val count = normalizeAsciiDigits(containersInput.trim()).toLongOrNull()
                    if (count == null || count <= 0L) {
                        errorMessage = posLocalText(
                            Res.string.pos_w17_drawer_invalid_containers_en,
                            Res.string.pos_w17_drawer_invalid_containers_ar,
                        )
                        return@PosPrimaryButton
                    }
                    val sessId = form.initialScalar(LocalField.SESSION_ID)
                        ?: activeShift?.record?.reference?.id?.let { LocalScalarValue.Identifier(it) }
                    val sessRev = form.initialScalar(LocalField.EXPECTED_SESSION_REVISION)
                        ?: activeShift?.record?.reference?.revision?.value?.let { LocalScalarValue.Integer(it) }
                    if (sessId == null || sessRev == null) {
                        errorMessage = localizedProblemText(LocalServiceProblem.INVALID_INPUT)
                        return@PosPrimaryButton
                    }
                    busy = true
                    errorMessage = null
                    scope.launch {
                        try {
                            val nowIso = UtcInstant(Clock.System.now()).canonicalString()
                            val values = buildList {
                                if (isCollect) {
                                    add(LocalScalarInput(LocalField.DEPOSIT_ID, form.initialScalar(LocalField.DEPOSIT_ID) ?: LocalScalarValue.Identifier(DomainId.random())))
                                    form.initialScalar(LocalField.SALE_ID)?.let { add(LocalScalarInput(LocalField.SALE_ID, it)) }
                                    form.initialScalar(LocalField.PORTION_ID)?.let { add(LocalScalarInput(LocalField.PORTION_ID, it)) }
                                } else {
                                    form.initialScalar(LocalField.DEPOSIT_ID)?.let { add(LocalScalarInput(LocalField.DEPOSIT_ID, it)) }
                                    form.initialScalar(LocalField.EXPECTED_REVISION)?.let { add(LocalScalarInput(LocalField.EXPECTED_REVISION, it)) }
                                    add(LocalScalarInput(LocalField.RETURN_ID, form.initialScalar(LocalField.RETURN_ID) ?: LocalScalarValue.Identifier(DomainId.random())))
                                }
                                add(LocalScalarInput(LocalField.SESSION_ID, sessId))
                                add(LocalScalarInput(LocalField.EXPECTED_SESSION_REVISION, sessRev))
                                add(LocalScalarInput(LocalField.CONTAINERS, LocalScalarValue.Integer(count)))
                                add(LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())))
                                add(LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(nowIso)))
                            }
                            val intent = LocalCommandIntent(
                                operationId = OperationId.random(),
                                action = form.action,
                                formVersion = form.version,
                                reference = null,
                                values = values,
                            )
                            when (val outcome = executeDrawerCommand(session.workflows, intent)) {
                                is DrawerCommandOutcome.Applied -> onSaved()
                                is DrawerCommandOutcome.Rejected -> {
                                    errorMessage = outcome.message
                                    runtime.notifyPendingChanged()
                                }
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
                value = containersInput,
                onValueChange = { raw ->
                    containersInput = raw.filter { it.isDigit() || it in '٠'..'٩' || it in '۰'..'۹' }.take(6)
                    errorMessage = null
                },
                singleLine = true,
                enabled = enabled && !busy,
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                label = {
                    Text(
                        posText(
                            Res.string.pos_w17_drawer_deposit_containers_label_en,
                            Res.string.pos_w17_drawer_deposit_containers_label_ar,
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
            errorMessage?.let { err ->
                Notice(
                    language.text(err),
                    caution = true,
                    code = "POS-CSH-028",
                    screen = "cash.drawer.modal.deposit",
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
                    if (busy) return@PosPrimaryButton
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
                    "POS-CSH-022" -> Notice(
                        language.text(err),
                        caution = true,
                        code = "POS-CSH-022",
                        screen = "cash.drawer.modal.closenote",
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    "POS-CSH-026" -> Notice(
                        language.text(err),
                        caution = true,
                        code = "POS-CSH-026",
                        screen = "cash.drawer.modal.recallfloat",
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClosedShiftReviewCard(
    record: LocalRecord,
    currency: Currency,
    defaultDrawerLabel: String,
    language: AppLanguage,
    canReview: Boolean,
    enabled: Boolean,
    onApprove: () -> Unit,
    onAddNote: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUkkeraTokens.current
    val localOffsetMinutes = remember { resolveLocalBranchUtcOffsetMinutes() }
    val drawerLabel = sanitizeDrawerDisplayLabel(localizeDrawerName(language.text(record.title), language), defaultDrawerLabel)
    val businessDate = record.valueByEnglishLabel("Branch business date", "Business date", "Date")?.english
        ?.trim()?.takeUnless { it.isEmpty() || looksLikeRawUuid(it) }
    val expectedText = record.valueByEnglishLabel(
        "Expected cash",
        "Expected cash at the original cut",
        "Expected at the original closing cut",
    )?.english?.trim()
    val countedText = record.valueByEnglishLabel("Counted cash")?.english?.trim()
    val varianceText = record.valueByEnglishLabel("Recorded variance", "Count minus original expected")?.english?.trim()
    val varianceMinor = parseMoneyMinorFromRecordText(varianceText, currency)
    val varianceNote = record.valueByEnglishLabel("Variance reason", "Reason")?.let { language.text(it).trim() }
        ?.takeUnless { it.isEmpty() || looksLikeRawUuid(it) }

    val rawStatus = record.status?.english?.trim()?.uppercase().orEmpty()
    val needsReview = rawStatus == "SUBMITTED_CLOSED"
    val statusLabel = if (needsReview) {
        posText(Res.string.pos_w17_drawer_status_needs_review_en, Res.string.pos_w17_drawer_status_needs_review_ar)
    } else {
        posText(Res.string.pos_w16_drawer_status_reviewed_en, Res.string.pos_w16_drawer_status_reviewed_ar)
    }

    val differenceDisplay = when {
        varianceMinor == 0L -> posText(
            Res.string.pos_w16_drawer_difference_exact_en,
            Res.string.pos_w16_drawer_difference_exact_ar,
        )
        varianceMinor != null && varianceMinor > 0L -> posText(
            Res.string.pos_w16_drawer_difference_over_en,
            Res.string.pos_w16_drawer_difference_over_ar,
            formatMoneyGrouped(Money(currency, varianceMinor), language),
        )
        varianceMinor != null && varianceMinor < 0L -> posText(
            Res.string.pos_w16_drawer_difference_short_en,
            Res.string.pos_w16_drawer_difference_short_ar,
            formatMoneyGrouped(Money(currency, abs(varianceMinor)), language),
        )
        varianceText != null -> formatLocalizedMoneyText(varianceText, language)
        else -> null
    }

    PosCard(
        padding = PaddingValues(16.dp),
        modifier = modifier.testTag("drawer-closed-shift-card-${record.reference.id.value}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = drawerLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.text.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                businessDate?.let {
                    Text(
                        text = formatDrawerDateOrTimestamp(it, language, localOffsetMinutes),
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.text.secondary,
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPill(
                    text = statusLabel,
                    caution = needsReview,
                )
                PosInfoDetailsButton(
                    title = posText(Res.string.pos_w18_drawer_tech_details_title_en, Res.string.pos_w18_drawer_tech_details_title_ar),
                    subtitle = posText(Res.string.pos_w18_drawer_tech_details_sub_en, Res.string.pos_w18_drawer_tech_details_sub_ar),
                    entries = buildList {
                        add(
                            PosTechnicalDetailEntry(
                                label = posText(Res.string.pos_w18_drawer_tech_session_id_en, Res.string.pos_w18_drawer_tech_session_id_ar),
                                value = record.reference.id.value,
                            ),
                        )
                        record.valueByEnglishLabel("Drawer", "Drawer ID")?.english?.trim()
                            ?.takeIf { it.isNotBlank() }?.let { did ->
                                add(
                                    PosTechnicalDetailEntry(
                                        label = posText(Res.string.pos_w18_drawer_tech_drawer_id_en, Res.string.pos_w18_drawer_tech_drawer_id_ar),
                                        value = did,
                                    ),
                                )
                            }
                        record.reference.revision?.let { rev ->
                            add(
                                PosTechnicalDetailEntry(
                                    label = posText(Res.string.pos_w18_drawer_tech_revision_en, Res.string.pos_w18_drawer_tech_revision_ar),
                                    value = language.digits(rev.value.toString()),
                                ),
                            )
                        }
                    },
                    closeLabel = copy(Copy.CLOSE),
                    copyLabel = posText(Res.string.pos_w18_drawer_copy_en, Res.string.pos_w18_drawer_copy_ar),
                    copiedLabel = posText(Res.string.pos_w18_drawer_copied_en, Res.string.pos_w18_drawer_copied_ar),
                    testTag = "drawer-closed-shift-info-${record.reference.id.value}",
                )
            }
        }

        val metrics = buildList {
            expectedText?.let {
                add(
                    posText(Res.string.pos_w16_drawer_history_expected_en, Res.string.pos_w16_drawer_history_expected_ar) to
                        formatLocalizedMoneyText(it, language),
                )
            }
            countedText?.let {
                add(
                    posText(Res.string.pos_w16_drawer_history_counted_en, Res.string.pos_w16_drawer_history_counted_ar) to
                        formatLocalizedMoneyText(it, language),
                )
            }
            differenceDisplay?.let {
                add(
                    posText(Res.string.pos_w16_drawer_history_variance_en, Res.string.pos_w16_drawer_history_variance_ar) to it,
                )
            }
        }
        if (metrics.isNotEmpty()) {
            HorizontalDivider(color = tokens.border.subtle)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                metrics.forEach { (label, value) ->
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        varianceNote?.let { note ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = tokens.surface.sunken,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, tokens.border.subtle),
            ) {
                Text(
                    text = "${posText(Res.string.pos_w17_drawer_variance_note_prefix_en, Res.string.pos_w17_drawer_variance_note_prefix_ar)}: $note",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.text.secondary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }

        if (canReview) {
            HorizontalDivider(color = tokens.border.subtle)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (needsReview) {
                    PosPrimaryButton(
                        text = posText(
                            Res.string.pos_w17_drawer_approve_shift_cta_en,
                            Res.string.pos_w17_drawer_approve_shift_cta_ar,
                        ),
                        glyph = Glyph.CHECK_CIRCLE,
                        enabled = enabled,
                        onClick = onApprove,
                        modifier = Modifier.testTag("drawer-approve-shift-${record.reference.id.value}"),
                    )
                }
                PosSecondaryButton(
                    text = posText(
                        Res.string.pos_w17_drawer_add_note_cta_en,
                        Res.string.pos_w17_drawer_add_note_cta_ar,
                    ),
                    glyph = Glyph.PLUS,
                    enabled = enabled,
                    onClick = onAddNote,
                    modifier = Modifier.testTag("drawer-add-note-${record.reference.id.value}"),
                )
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
    val localOffsetMinutes = remember { resolveLocalBranchUtcOffsetMinutes() }
    val isCount = record.reference.kind == LocalRecordKind.CASH_COUNT
    val businessDate = record.valueByEnglishLabel("Branch business date", "Business date", "Evidence time")?.english
        ?.trim()?.takeUnless { it.isEmpty() || looksLikeRawUuid(it) }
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
                        text = formatDrawerDateOrTimestamp(it, language, localOffsetMinutes),
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.text.secondary,
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPill(
                    text = statusLabel,
                    info = rawStatus == "SUBMITTED_CLOSED",
                )
                PosInfoDetailsButton(
                    title = posText(Res.string.pos_w18_drawer_tech_details_title_en, Res.string.pos_w18_drawer_tech_details_title_ar),
                    subtitle = posText(Res.string.pos_w18_drawer_tech_details_sub_en, Res.string.pos_w18_drawer_tech_details_sub_ar),
                    entries = buildList {
                        add(
                            PosTechnicalDetailEntry(
                                label = posText(Res.string.pos_w18_drawer_tech_record_id_en, Res.string.pos_w18_drawer_tech_record_id_ar),
                                value = record.reference.id.value,
                            ),
                        )
                        record.reference.revision?.let { rev ->
                            add(
                                PosTechnicalDetailEntry(
                                    label = posText(Res.string.pos_w18_drawer_tech_revision_en, Res.string.pos_w18_drawer_tech_revision_ar),
                                    value = language.digits(rev.value.toString()),
                                ),
                            )
                        }
                    },
                    closeLabel = copy(Copy.CLOSE),
                    copyLabel = posText(Res.string.pos_w18_drawer_copy_en, Res.string.pos_w18_drawer_copy_ar),
                    copiedLabel = posText(Res.string.pos_w18_drawer_copied_en, Res.string.pos_w18_drawer_copied_ar),
                    testTag = "drawer-history-record-info-${record.reference.id.value}",
                )
            }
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
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
