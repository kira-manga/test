package com.ukkera.pos.app

import com.ukkera.pos.app.peripherals.LocalScanInputCoordinatorV1
import com.ukkera.pos.app.resources.Res
import com.ukkera.pos.app.resources.pos_w19_drawer_counter_numbered_ar
import com.ukkera.pos.app.resources.pos_w19_drawer_counter_numbered_en
import com.ukkera.pos.app.resources.pos_w19_drawer_main_counter_ar
import com.ukkera.pos.app.resources.pos_w19_drawer_main_counter_en
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.extractCurrencyFromLocalText
import com.ukkera.pos.app.ui.formatMoneyCanonical
import com.ukkera.pos.app.ui.hasExplicitCurrencyToken
import com.ukkera.pos.app.ui.posResolvedText
import com.ukkera.pos.app.ui.sanitizeDisplayTitle
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.UtcInstant
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.datetime.TimeZone
import kotlinx.datetime.offsetAt

internal enum class UiCashCustodianStatus {
    CONFIGURED,
    ALREADY_CONFIGURED,
    UNAUTHORIZED,
    SKIPPED,
    FAILED,
}

internal data class UiCashCustodianOutcome(
    val custodianStatus: UiCashCustodianStatus,
    val drawerStatus: UiCashCustodianStatus,
) {
    val custodianReady: Boolean
        get() = custodianStatus == UiCashCustodianStatus.CONFIGURED ||
            custodianStatus == UiCashCustodianStatus.ALREADY_CONFIGURED

    val drawerReady: Boolean
        get() = drawerStatus == UiCashCustodianStatus.CONFIGURED ||
            drawerStatus == UiCashCustodianStatus.ALREADY_CONFIGURED
}

internal sealed interface CashShiftReadiness {
    data class OpenSession(
        val sessionId: DomainId,
        val status: String,
    ) : CashShiftReadiness

    data class ReadyToOpen(
        val openForm: LocalActionForm,
        val drawers: List<LocalReferenceChoice>,
        val defaultDrawer: LocalReferenceChoice,
        val currency: Currency,
    ) : CashShiftReadiness

    data class NeedsDrawerSetup(
        val canConfigure: Boolean,
    ) : CashShiftReadiness

    data class AllDrawersInUse(
        val canConfigure: Boolean,
        val existingDrawerCount: Int,
        val suggestedDrawerLabel: String,
    ) : CashShiftReadiness

    data class NeedsCustodianSetup(
        val canConfigure: Boolean,
    ) : CashShiftReadiness

    data object Unavailable : CashShiftReadiness
}

internal sealed interface QuickOpenCashShiftResult {
    data class Opened(
        val sessionId: DomainId,
        val recorded: LocalOperationResult.Recorded,
    ) : QuickOpenCashShiftResult

    data class Rejected(val message: LocalText) : QuickOpenCashShiftResult

    data class NeedsRecovery(
        val operationId: OperationId,
        val problem: LocalServiceProblem?,
    ) : QuickOpenCashShiftResult

    data class Unavailable(val problem: LocalServiceProblem) : QuickOpenCashShiftResult
}

private val UI_CASH_CUSTODY_ACTIONS: Set<SecurityAction> = setOf(
    SecurityAction.CASH_OPEN,
    SecurityAction.CASH_READ,
    SecurityAction.ORDER_CREATE,
    SecurityAction.CASH_CONFIGURE,
)

internal fun grantsNeedCashCustody(grants: List<PermissionGrant>): Boolean =
    grants.any { it.permission.action in UI_CASH_CUSTODY_ACTIONS }

internal fun sanitizeOpeningFloatInput(raw: String): String {
    val normalized = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw).replace('٫', '.')
    var seenDot = false
    return buildString(normalized.length.coerceAtMost(14)) {
        for (ch in normalized) {
            if (length >= 14) break
            when {
                ch in '0'..'9' -> append(ch)
                ch == '.' && !seenDot -> {
                    seenDot = true
                    append(ch)
                }
            }
        }
    }
}

internal fun defaultRegisterDrawerLabel(language: AppLanguage = AppLanguage.ENGLISH): String =
    posResolvedText(
        language,
        Res.string.pos_w19_drawer_main_counter_en,
        Res.string.pos_w19_drawer_main_counter_ar,
    )

internal fun localizedCounterDrawerLabel(counterNumber: Int, language: AppLanguage = AppLanguage.ENGLISH): String =
    posResolvedText(
        language,
        Res.string.pos_w19_drawer_counter_numbered_en,
        Res.string.pos_w19_drawer_counter_numbered_ar,
        language.digits(counterNumber.toString()),
    )

internal fun localizeDrawerName(raw: String, language: AppLanguage): String {
    val trimmed = raw.trim()
    if (trimmed.equals("Main Counter", ignoreCase = true) || trimmed == "الكاشير الرئيسي") {
        return defaultRegisterDrawerLabel(language)
    }
    val counterMatch = Regex("^(?:Counter|كاشير)\\s+([0-9٠-٩۰-۹]+)$", RegexOption.IGNORE_CASE).matchEntire(trimmed)
    if (counterMatch != null) {
        val number = com.ukkera.pos.app.ui.normalizeAsciiDigits(counterMatch.groupValues[1]).toIntOrNull()
        if (number != null) return localizedCounterDrawerLabel(number, language)
    }
    return trimmed
}

internal fun resolveLocalBranchUtcOffsetMinutes(
    instant: UtcInstant = UtcInstant(Clock.System.now()),
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): Int = timeZone.offsetAt(instant.value).totalSeconds / 60

internal fun resolveLocalBusinessDateIso(
    instant: UtcInstant,
    utcOffsetMinutes: Int = resolveLocalBranchUtcOffsetMinutes(instant),
    cutoffMinute: Int = 0,
): String = OperationalBusinessDay.resolveBusinessDate(
    instant = instant,
    utcOffsetMinutes = utcOffsetMinutes,
    cutoffMinute = cutoffMinute,
).toString()

internal fun nextRegisterDrawerLabel(
    existingDrawers: List<LocalRecord>,
    language: AppLanguage = AppLanguage.ENGLISH,
): String {
    val existingTitles = existingDrawers.flatMap { record ->
        listOf(
            record.title.english.trim(),
            sanitizeDisplayTitle(record.title.english, ""),
            record.title.arabic.trim(),
            sanitizeDisplayTitle(record.title.arabic, ""),
        )
    }.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()

    var counterNumber = 2
    while (counterNumber <= 999) {
        val candidates = listOf(
            "counter $counterNumber",
            "كاشير $counterNumber",
            "كاشير ${AppLanguage.ARABIC.digits(counterNumber.toString())}",
        )
        val collides = existingTitles.any { title ->
            candidates.any { lower ->
                title == lower ||
                    title.startsWith("$lower ") ||
                    title.startsWith("$lower·") ||
                    title.startsWith("$lower(") ||
                    title.startsWith("$lower-")
            }
        }
        if (!collides) return localizedCounterDrawerLabel(counterNumber, language)
        counterNumber++
    }
    return localizedCounterDrawerLabel(existingDrawers.size + 1, language)
}

internal fun classifyCashShiftReadiness(
    page: LocalWorkflowPage,
    fallbackCurrency: Currency,
    actorId: DomainId? = null,
    language: AppLanguage = AppLanguage.ENGLISH,
): CashShiftReadiness {
    val openSession = page.records.firstOrNull { it.reference.kind == LocalRecordKind.CASH_SESSION }
    if (openSession != null) {
        return CashShiftReadiness.OpenSession(
            sessionId = openSession.reference.id,
            status = openSession.status?.english.orEmpty(),
        )
    }

    val openForm = page.forms.firstOrNull { it.action == LocalAction.CASH_OPEN }
    if (openForm != null) {
        val scalars = openForm.fields.filterIsInstance<LocalFormField.Scalar>()
        val drawers = scalars.firstOrNull { it.field == LocalField.DRAWER_ID }?.references.orEmpty()
        if (drawers.isNotEmpty()) {
            val openingFloatHelp = scalars.firstOrNull { it.field == LocalField.OPENING_FLOAT }?.help
            val formCurrency = openingFloatHelp?.takeIf(::hasExplicitCurrencyToken)
                ?.let(::extractCurrencyFromLocalText)
                ?: fallbackCurrency
            return CashShiftReadiness.ReadyToOpen(
                openForm = openForm,
                drawers = drawers,
                defaultDrawer = drawers.first(),
                currency = formCurrency,
            )
        }
    }

    val canConfigureCustodian = page.forms.any { it.action == LocalAction.CUSTODIAN_CONFIGURE }
    val canConfigureDrawer = page.forms.any { it.action == LocalAction.DRAWER_CONFIGURE }
    val custodianRecord = if (actorId != null) {
        page.records.firstOrNull {
            it.reference.kind == LocalRecordKind.CUSTODIAN && it.reference.id == actorId
        }
    } else {
        page.records.firstOrNull { it.reference.kind == LocalRecordKind.CUSTODIAN }
    }

    if (custodianRecord != null && custodianRecord.reference.revision == null) {
        return CashShiftReadiness.NeedsCustodianSetup(canConfigure = canConfigureCustodian)
    }

    if (custodianRecord != null && custodianRecord.reference.revision != null) {
        val drawerRecords = page.records.filter { it.reference.kind == LocalRecordKind.DRAWER }
        if (drawerRecords.isEmpty()) {
            return CashShiftReadiness.NeedsDrawerSetup(canConfigure = canConfigureDrawer)
        }
        return CashShiftReadiness.AllDrawersInUse(
            canConfigure = canConfigureDrawer,
            existingDrawerCount = drawerRecords.size,
            suggestedDrawerLabel = nextRegisterDrawerLabel(drawerRecords, language),
        )
    }

    if (canConfigureCustodian || canConfigureDrawer) {
        return CashShiftReadiness.NeedsCustodianSetup(canConfigure = canConfigureCustodian)
    }

    return CashShiftReadiness.Unavailable
}

internal suspend fun probeCashShiftReadiness(
    workflows: LocalWorkflowGateway,
    fallbackCurrency: Currency,
    actorId: DomainId? = null,
    language: AppLanguage = AppLanguage.ENGLISH,
): CashShiftReadiness {
    if (workflows === UnavailableLocalWorkflows) return CashShiftReadiness.Unavailable
    val read = try {
        workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        return CashShiftReadiness.Unavailable
    }
    return when (read) {
        is LocalReadResult.Available -> classifyCashShiftReadiness(read.page, fallbackCurrency, actorId, language)
        is LocalReadResult.Unavailable -> CashShiftReadiness.Unavailable
    }
}

private suspend fun ackRecordedWithRetry(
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

private sealed interface UiStageSubmitOutcome {
    data class Recorded(val result: LocalOperationResult.Recorded) : UiStageSubmitOutcome
    data class NotStaged(val problem: LocalServiceProblem) : UiStageSubmitOutcome
    data object Failed : UiStageSubmitOutcome
}

private suspend fun stageSubmitAckClean(
    workflows: LocalWorkflowGateway,
    intent: LocalCommandIntent,
): UiStageSubmitOutcome {
    val staged = try {
        workflows.stage(intent)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Throwable) {
        PosDiag.warn("ui.cash_provision", "stage_failed", fields = mapOf("action" to intent.action.name), error = failure)
        return UiStageSubmitOutcome.Failed
    }
    return when (staged) {
        is LocalStageResult.NotStaged -> UiStageSubmitOutcome.NotStaged(staged.problem)
        is LocalStageResult.Uncertain -> UiStageSubmitOutcome.Failed
        is LocalStageResult.Staged -> {
            val opId = staged.operation.operationId
            val submitted = try {
                workflows.submit(opId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                PosDiag.warn("ui.cash_provision", "submit_failed", fields = mapOf("action" to intent.action.name), error = failure)
                return UiStageSubmitOutcome.Failed
            }
            when (submitted) {
                is LocalOperationResult.Recorded -> {
                    ackRecordedWithRetry(workflows, submitted.operationId)
                    UiStageSubmitOutcome.Recorded(submitted)
                }
                is LocalOperationResult.Pending -> {
                    if (submitted.operation.phase == LocalPendingPhase.RECORDED_UNACKNOWLEDGED) {
                        ackRecordedWithRetry(workflows, submitted.operation.operationId)
                    }
                    UiStageSubmitOutcome.Failed
                }
                is LocalOperationResult.Unresolved -> {
                    val lookup = try {
                        workflows.lookup(opId)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Throwable) {
                        null
                    }
                    if (lookup is LocalOperationResult.Recorded) {
                        ackRecordedWithRetry(workflows, lookup.operationId)
                        UiStageSubmitOutcome.Recorded(lookup)
                    } else {
                        UiStageSubmitOutcome.Failed
                    }
                }
            }
        }
    }
}

internal fun isDuplicateAllocation(recorded: LocalOperationResult.Recorded): Boolean =
    recorded.decision == LocalRecordedDecision.REJECTED &&
        (recorded.rejectionCode == "DUPLICATE_SOURCE_ALLOCATION" ||
            recorded.message.english.contains("DUPLICATE_SOURCE_ALLOCATION", ignoreCase = true))

internal suspend fun ensureCashCustodianConfiguredUi(
    workflows: LocalWorkflowGateway,
    actorId: DomainId,
    ensureDefaultDrawer: Boolean = false,
    defaultDrawerLabel: String = "",
    forceCreateDrawer: Boolean = false,
    language: AppLanguage = AppLanguage.ENGLISH,
): UiCashCustodianOutcome {
    if (workflows === UnavailableLocalWorkflows) {
        return UiCashCustodianOutcome(UiCashCustodianStatus.SKIPPED, UiCashCustodianStatus.SKIPPED)
    }
    val initialRead = try {
        workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Throwable) {
        PosDiag.warn("ui.cash_provision", "initial_read_failed", error = failure)
        return UiCashCustodianOutcome(
            UiCashCustodianStatus.FAILED,
            if (ensureDefaultDrawer) UiCashCustodianStatus.FAILED else UiCashCustodianStatus.SKIPPED,
        )
    }
    val page = when (initialRead) {
        is LocalReadResult.Available -> initialRead.page
        is LocalReadResult.Unavailable -> {
            val status = when (initialRead.problem) {
                LocalServiceProblem.DENIED -> UiCashCustodianStatus.UNAUTHORIZED
                LocalServiceProblem.NOT_CONFIGURED, LocalServiceProblem.NOT_IMPLEMENTED -> UiCashCustodianStatus.SKIPPED
                else -> UiCashCustodianStatus.FAILED
            }
            return UiCashCustodianOutcome(
                status,
                if (ensureDefaultDrawer) status else UiCashCustodianStatus.SKIPPED,
            )
        }
    }

    val canConfigureCustodian = page.forms.any { it.action == LocalAction.CUSTODIAN_CONFIGURE }
    val canConfigureDrawer = page.forms.any { it.action == LocalAction.DRAWER_CONFIGURE }
    val custodianAlreadyConfigured = page.records.any {
        it.reference.kind == LocalRecordKind.CUSTODIAN &&
            it.reference.id == actorId &&
            it.reference.revision != null
    }

    val custodianStatus = if (custodianAlreadyConfigured) {
        UiCashCustodianStatus.ALREADY_CONFIGURED
    } else if (!canConfigureCustodian) {
        UiCashCustodianStatus.UNAUTHORIZED
    } else {
        when (
            val outcome = stageSubmitAckClean(
                workflows = workflows,
                intent = LocalCommandIntent(
                    operationId = OperationId.random(),
                    action = LocalAction.CUSTODIAN_CONFIGURE,
                    formVersion = 1,
                    reference = null,
                    values = listOf(
                        LocalScalarInput(LocalField.CUSTODIAN_ID, LocalScalarValue.Identifier(actorId)),
                    ),
                ),
            )
        ) {
            is UiStageSubmitOutcome.Recorded -> when {
                outcome.result.decision == LocalRecordedDecision.APPLIED -> UiCashCustodianStatus.CONFIGURED
                isDuplicateAllocation(outcome.result) -> UiCashCustodianStatus.ALREADY_CONFIGURED
                else -> UiCashCustodianStatus.FAILED
            }
            is UiStageSubmitOutcome.NotStaged -> when (outcome.problem) {
                LocalServiceProblem.DENIED -> UiCashCustodianStatus.UNAUTHORIZED
                else -> UiCashCustodianStatus.FAILED
            }
            UiStageSubmitOutcome.Failed -> UiCashCustodianStatus.FAILED
        }
    }

    val hasKnownDrawer = page.records.any {
        it.reference.kind == LocalRecordKind.DRAWER || it.reference.kind == LocalRecordKind.CASH_SESSION
    }
    val callerConfiguredBefore = page.records.any {
        it.reference.kind == LocalRecordKind.CUSTODIAN && it.reference.revision != null
    }

    val drawerStatus = if (!ensureDefaultDrawer) {
        UiCashCustodianStatus.SKIPPED
    } else if (!canConfigureDrawer) {
        UiCashCustodianStatus.UNAUTHORIZED
    } else if (hasKnownDrawer && !forceCreateDrawer) {
        UiCashCustodianStatus.ALREADY_CONFIGURED
    } else {
        val shouldCreateDrawer = if (callerConfiguredBefore) {
            true
        } else {
            val postRead = try {
                workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            }
            val postPage = (postRead as? LocalReadResult.Available)?.page
            when {
                postPage == null -> false
                !forceCreateDrawer && postPage.records.any {
                    it.reference.kind == LocalRecordKind.DRAWER || it.reference.kind == LocalRecordKind.CASH_SESSION
                } -> {
                    return UiCashCustodianOutcome(custodianStatus, UiCashCustodianStatus.ALREADY_CONFIGURED)
                }
                postPage.records.any {
                    it.reference.kind == LocalRecordKind.CUSTODIAN && it.reference.revision != null
                } -> true
                else -> false
            }
        }
        if (!shouldCreateDrawer) {
            UiCashCustodianStatus.SKIPPED
        } else {
            when (
                val outcome = stageSubmitAckClean(
                    workflows = workflows,
                    intent = LocalCommandIntent(
                        operationId = OperationId.random(),
                        action = LocalAction.DRAWER_CONFIGURE,
                        formVersion = 1,
                        reference = null,
                        values = listOf(
                            LocalScalarInput(LocalField.DRAWER_ID, LocalScalarValue.Identifier(DomainId.random())),
                            LocalScalarInput(
                                LocalField.LABEL,
                                LocalScalarValue.Text(defaultDrawerLabel.trim().ifEmpty { defaultRegisterDrawerLabel(language) }),
                            ),
                        ),
                    ),
                )
            ) {
                is UiStageSubmitOutcome.Recorded -> when {
                    outcome.result.decision == LocalRecordedDecision.APPLIED -> UiCashCustodianStatus.CONFIGURED
                    isDuplicateAllocation(outcome.result) -> UiCashCustodianStatus.ALREADY_CONFIGURED
                    else -> UiCashCustodianStatus.FAILED
                }
                is UiStageSubmitOutcome.NotStaged -> when (outcome.problem) {
                    LocalServiceProblem.DENIED -> UiCashCustodianStatus.UNAUTHORIZED
                    else -> UiCashCustodianStatus.FAILED
                }
                UiStageSubmitOutcome.Failed -> UiCashCustodianStatus.FAILED
            }
        }
    }

    return UiCashCustodianOutcome(custodianStatus = custodianStatus, drawerStatus = drawerStatus)
}

internal suspend fun executeQuickOpenCashShift(
    workflows: LocalWorkflowGateway,
    openForm: LocalActionForm,
    drawer: LocalReferenceChoice,
    openingFloatMinor: Long,
    currency: Currency,
    clock: Clock = Clock.System,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
    utcOffsetMinutes: Int? = null,
    cutoffMinute: Int = 0,
): QuickOpenCashShiftResult {
    if (openingFloatMinor < 0L) {
        return QuickOpenCashShiftResult.Unavailable(LocalServiceProblem.INVALID_INPUT)
    }
    val expectedCustodianRev = openForm.fields
        .filterIsInstance<LocalFormField.Scalar>()
        .firstOrNull { it.field == LocalField.EXPECTED_CUSTODIAN_REVISION }
        ?.initialValue
        ?: return QuickOpenCashShiftResult.Unavailable(LocalServiceProblem.INVALID_INPUT)

    val sessionId = DomainId.random()
    val nowInstant = UtcInstant(clock.now())
    val nowIso = nowInstant.canonicalString()
    val effectiveOffsetMinutes = utcOffsetMinutes ?: resolveLocalBranchUtcOffsetMinutes(nowInstant, timeZone)
    val businessDate = resolveLocalBusinessDateIso(
        instant = nowInstant,
        utcOffsetMinutes = effectiveOffsetMinutes,
        cutoffMinute = cutoffMinute,
    )
    val openingFloatCanonical = formatMoneyCanonical(openingFloatMinor, currency)
    val intent = LocalCommandIntent(
        operationId = OperationId.random(),
        action = LocalAction.CASH_OPEN,
        formVersion = openForm.version,
        reference = null,
        values = listOf(
            LocalScalarInput(LocalField.SESSION_ID, LocalScalarValue.Identifier(sessionId)),
            LocalScalarInput(LocalField.DRAWER_ID, LocalScalarValue.Reference(drawer.reference)),
            LocalScalarInput(LocalField.EXPECTED_CUSTODIAN_REVISION, expectedCustodianRev),
            LocalScalarInput(LocalField.BUSINESS_DATE, LocalScalarValue.Date(businessDate)),
            LocalScalarInput(LocalField.SOURCE_ID, LocalScalarValue.Identifier(DomainId.random())),
            LocalScalarInput(LocalField.OPENING_FLOAT, LocalScalarValue.Decimal(openingFloatCanonical)),
            LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
            LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(nowIso)),
        ),
    )

    val staged = try {
        workflows.stage(intent)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        return QuickOpenCashShiftResult.Unavailable(LocalServiceProblem.UNAVAILABLE)
    }

    return when (staged) {
        is LocalStageResult.NotStaged -> QuickOpenCashShiftResult.Unavailable(staged.problem)
        is LocalStageResult.Uncertain -> QuickOpenCashShiftResult.NeedsRecovery(staged.operationId, staged.accessProblem)
        is LocalStageResult.Staged -> {
            val opId = staged.operation.operationId
            val submitted = try {
                workflows.submit(opId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                return QuickOpenCashShiftResult.NeedsRecovery(opId, LocalServiceProblem.UNAVAILABLE)
            }
            when (submitted) {
                is LocalOperationResult.Recorded -> {
                    val ackProblem = ackRecordedWithRetry(workflows, submitted.operationId)
                    if (ackProblem != null) {
                        QuickOpenCashShiftResult.NeedsRecovery(submitted.operationId, ackProblem)
                    } else if (submitted.decision == LocalRecordedDecision.APPLIED) {
                        QuickOpenCashShiftResult.Opened(sessionId = sessionId, recorded = submitted)
                    } else {
                        QuickOpenCashShiftResult.Rejected(submitted.message)
                    }
                }
                is LocalOperationResult.Pending -> QuickOpenCashShiftResult.NeedsRecovery(submitted.operation.operationId, null)
                is LocalOperationResult.Unresolved -> QuickOpenCashShiftResult.NeedsRecovery(submitted.operationId, submitted.problem)
            }
        }
    }
}
