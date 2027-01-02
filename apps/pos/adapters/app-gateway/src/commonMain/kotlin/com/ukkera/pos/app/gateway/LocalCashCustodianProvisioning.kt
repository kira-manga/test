package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.LocalAcknowledgementResult
import com.ukkera.pos.app.LocalAction
import com.ukkera.pos.app.LocalAdministrationUiGateway
import com.ukkera.pos.app.LocalCommandIntent
import com.ukkera.pos.app.LocalField
import com.ukkera.pos.app.LocalOperationResult
import com.ukkera.pos.app.LocalPendingPhase
import com.ukkera.pos.app.LocalReadResult
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalRecordedDecision
import com.ukkera.pos.app.LocalScalarInput
import com.ukkera.pos.app.LocalScalarValue
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalStageResult
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowGateway
import com.ukkera.pos.app.LocalWorkflowPage
import com.ukkera.pos.app.LocalWorkflowQuery
import com.ukkera.pos.app.gateway.setup.LocalSetupMonitor
import com.ukkera.pos.app.gateway.setup.withSetupLock
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.LocalAdministrationDirectory
import com.ukkera.pos.security.LocalAdministrationQuery
import com.ukkera.pos.security.LocalAdministrationReadResult
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

public enum class CashCustodianProvisionStatus {
    CONFIGURED,
    ALREADY_CONFIGURED,
    UNAUTHORIZED,
    SKIPPED,
    FAILED,
}

public data class CashCustodianProvisionOutcome(
    public val custodianStatus: CashCustodianProvisionStatus,
    public val drawerStatus: CashCustodianProvisionStatus,
    public val safeStatus: CashCustodianProvisionStatus = CashCustodianProvisionStatus.SKIPPED,
    public val verifiedDrawerLabel: String? = null,
) {
    public val custodianReady: Boolean
        get() = custodianStatus == CashCustodianProvisionStatus.CONFIGURED ||
            custodianStatus == CashCustodianProvisionStatus.ALREADY_CONFIGURED

    public val drawerReady: Boolean
        get() = drawerStatus == CashCustodianProvisionStatus.CONFIGURED ||
            drawerStatus == CashCustodianProvisionStatus.ALREADY_CONFIGURED

    public val safeReady: Boolean
        get() = safeStatus == CashCustodianProvisionStatus.CONFIGURED ||
            safeStatus == CashCustodianProvisionStatus.ALREADY_CONFIGURED
}

private val CASH_CUSTODY_ACTIONS: Set<SecurityAction> = setOf(
    SecurityAction.CASH_OPEN,
    SecurityAction.CASH_READ,
    SecurityAction.CASH_MOVE,
    SecurityAction.CASH_CLOSE,
    SecurityAction.ORDER_CREATE,
    SecurityAction.COLLECTION_BEGIN,
    SecurityAction.COLLECTION_ATTEST,
    SecurityAction.COLLECTION_FINALIZE,
    SecurityAction.CASH_CONFIGURE,
)

internal fun actionsNeedCashCustody(actions: Collection<SecurityAction>): Boolean =
    actions.any { it in CASH_CUSTODY_ACTIONS }

private sealed interface CleanStageSubmitOutcome {
    data class Recorded(val result: LocalOperationResult.Recorded) : CleanStageSubmitOutcome
    data class NotStaged(val problem: LocalServiceProblem) : CleanStageSubmitOutcome
    data object Failed : CleanStageSubmitOutcome
}

private const val ACK_CLEANUP_TIMEOUT_MILLIS: Long = 10_000L
private val ACK_BACKOFF_MILLIS: LongArray = longArrayOf(200L, 500L)
private val TRANSIENT_RETRY_BACKOFF_MILLIS: LongArray = longArrayOf(200L, 500L)

private suspend fun acknowledgeCleanly(
    workflows: LocalWorkflowGateway,
    operationId: OperationId,
    actionName: String = "UNKNOWN",
): Boolean {
    var lastProblem: String = "UNKNOWN"
    for (attempt in 0..2) {
        try {
            when (val ack = workflows.acknowledgeRecorded(operationId)) {
                is LocalAcknowledgementResult.Acknowledged -> return true
                is LocalAcknowledgementResult.Unresolved -> {
                    lastProblem = ack.problem.name
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            lastProblem = failure::class.simpleName ?: "Throwable"
        }
        if (attempt < ACK_BACKOFF_MILLIS.size) delay(ACK_BACKOFF_MILLIS[attempt])
    }
    PosDiag.warn(
        component = "cash.provision",
        event = "ack_cleanup_failed",
        fields = mapOf(
            "action" to actionName,
            "operationId" to operationId.value,
            "problem" to lastProblem,
        ),
    )
    return false
}

/**
 * Drains any `RECORDED_UNACKNOWLEDGED` pending operations already sitting in the client journal
 * before staging another cash configuration command (preventing `NotStaged(RETRY_LATER)` cascades
 * between `CUSTODIAN_CONFIGURE`, `DRAWER_CONFIGURE`, and `SAFE_CONFIGURE`).
 */
private suspend fun drainUnacknowledgedPending(workflows: LocalWorkflowGateway): Boolean {
    val pending = try {
        workflows.pending()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Throwable) {
        PosDiag.warn("cash.provision", "drain_pending_read_failed", error = failure)
        return false
    }
    if (pending !is com.ukkera.pos.app.LocalPendingResult.Available) return false
    var drainedAny = false
    for (op in pending.operations) {
        if (op.phase == LocalPendingPhase.RECORDED_UNACKNOWLEDGED) {
            val acked = withContext(NonCancellable) {
                withTimeoutOrNull(ACK_CLEANUP_TIMEOUT_MILLIS) {
                    acknowledgeCleanly(workflows, op.operationId, op.action.name)
                } == true
            }
            if (acked) drainedAny = true
        }
    }
    return drainedAny
}

private suspend fun stageSubmitAndAckCleanly(
    workflows: LocalWorkflowGateway,
    intent: LocalCommandIntent,
    drainPendingBeforeStage: Boolean = false,
): CleanStageSubmitOutcome {
    if (drainPendingBeforeStage) {
        drainUnacknowledgedPending(workflows)
    }
    var currentIntent = intent
    var lastNotStaged: LocalServiceProblem? = null
    for (stageAttempt in 0..2) {
        val staged = try {
            workflows.stage(currentIntent)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            PosDiag.warn(
                component = "cash.provision",
                event = "stage_failed",
                fields = mapOf("action" to currentIntent.action.name, "attempt" to (stageAttempt + 1).toString()),
                error = failure,
            )
            return CleanStageSubmitOutcome.Failed
        }
        when (staged) {
            is LocalStageResult.NotStaged -> {
                lastNotStaged = staged.problem
                if (staged.problem == LocalServiceProblem.RETRY_LATER && stageAttempt < TRANSIENT_RETRY_BACKOFF_MILLIS.size) {
                    drainUnacknowledgedPending(workflows)
                    delay(TRANSIENT_RETRY_BACKOFF_MILLIS[stageAttempt])
                    currentIntent = LocalCommandIntent(
                        operationId = OperationId.random(),
                        action = currentIntent.action,
                        formVersion = currentIntent.formVersion,
                        reference = currentIntent.reference,
                        values = currentIntent.values,
                        lineField = currentIntent.lineField,
                        lines = currentIntent.lines,
                        arrivalEvidence = currentIntent.arrivalEvidence,
                    )
                    continue
                }
                PosDiag.warn(
                    component = "cash.provision",
                    event = "stage_not_staged",
                    fields = mapOf(
                        "action" to currentIntent.action.name,
                        "problem" to staged.problem.name,
                        "attempt" to (stageAttempt + 1).toString(),
                    ),
                )
                return CleanStageSubmitOutcome.NotStaged(staged.problem)
            }
            is LocalStageResult.Uncertain -> {
                PosDiag.warn(
                    component = "cash.provision",
                    event = "stage_uncertain",
                    fields = mapOf("action" to currentIntent.action.name, "attempt" to (stageAttempt + 1).toString()),
                )
                return CleanStageSubmitOutcome.Failed
            }
            is LocalStageResult.Staged -> {
                // Once staged, finish submit/lookup/ACK under NonCancellable so caller timeouts or
                // UI cancellation never strand an unacknowledged operation in the client journal.
                val opId = staged.operation.operationId
                return withContext(NonCancellable) {
                    finishStagedOperation(workflows, opId, currentIntent.action.name)
                }
            }
        }
    }
    return lastNotStaged?.let { CleanStageSubmitOutcome.NotStaged(it) } ?: CleanStageSubmitOutcome.Failed
}

private suspend fun finishStagedOperation(
    workflows: LocalWorkflowGateway,
    opId: OperationId,
    actionName: String,
): CleanStageSubmitOutcome {
    for (submitAttempt in 0..2) {
        val submitted = try {
            workflows.submit(opId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            PosDiag.warn(
                component = "cash.provision",
                event = "submit_failed",
                fields = mapOf("action" to actionName, "attempt" to (submitAttempt + 1).toString()),
                error = failure,
            )
            null
        }
        when (submitted) {
            is LocalOperationResult.Recorded -> {
                withTimeoutOrNull(ACK_CLEANUP_TIMEOUT_MILLIS) {
                    acknowledgeCleanly(workflows, submitted.operationId, actionName)
                }
                if (submitted.decision != LocalRecordedDecision.APPLIED && !isAlreadyConfiguredRejection(submitted)) {
                    PosDiag.warn(
                        component = "cash.provision",
                        event = "submit_recorded_rejected",
                        fields = mapOf(
                            "action" to actionName,
                            "decision" to submitted.decision.name,
                            "reason" to submitted.message.english.take(160),
                        ),
                    )
                }
                return CleanStageSubmitOutcome.Recorded(submitted)
            }
            is LocalOperationResult.Pending -> {
                if (submitted.operation.phase == LocalPendingPhase.RECORDED_UNACKNOWLEDGED) {
                    withTimeoutOrNull(ACK_CLEANUP_TIMEOUT_MILLIS) {
                        acknowledgeCleanly(workflows, submitted.operation.operationId, actionName)
                    }
                }
                PosDiag.warn(
                    component = "cash.provision",
                    event = "submit_returned_pending",
                    fields = mapOf("action" to actionName, "phase" to submitted.operation.phase.name),
                )
                return CleanStageSubmitOutcome.Failed
            }
            is LocalOperationResult.Unresolved, null -> {
                val problemName = (submitted as? LocalOperationResult.Unresolved)?.problem?.name ?: "EXCEPTION"
                val lookedUp = try {
                    workflows.lookup(opId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    PosDiag.warn(
                        component = "cash.provision",
                        event = "lookup_after_unresolved_failed",
                        fields = mapOf("action" to actionName, "submitProblem" to problemName),
                        error = failure,
                    )
                    null
                }
                when (lookedUp) {
                    is LocalOperationResult.Recorded -> {
                        withTimeoutOrNull(ACK_CLEANUP_TIMEOUT_MILLIS) {
                            acknowledgeCleanly(workflows, lookedUp.operationId, actionName)
                        }
                        return CleanStageSubmitOutcome.Recorded(lookedUp)
                    }
                    is LocalOperationResult.Pending -> {
                        if (lookedUp.operation.phase == LocalPendingPhase.RECORDED_UNACKNOWLEDGED) {
                            withTimeoutOrNull(ACK_CLEANUP_TIMEOUT_MILLIS) {
                                acknowledgeCleanly(workflows, lookedUp.operation.operationId, actionName)
                            }
                            return CleanStageSubmitOutcome.Failed
                        }
                        val transientProblem = (submitted as? LocalOperationResult.Unresolved)?.problem
                        val retryable = lookedUp.operation.submitAllowed &&
                            (transientProblem == null || transientProblem == LocalServiceProblem.RETRY_LATER)
                        if (retryable && submitAttempt < TRANSIENT_RETRY_BACKOFF_MILLIS.size) {
                            delay(TRANSIENT_RETRY_BACKOFF_MILLIS[submitAttempt])
                            continue
                        }
                        PosDiag.warn(
                            component = "cash.provision",
                            event = "submit_unresolved_still_pending",
                            fields = mapOf(
                                "action" to actionName,
                                "problem" to problemName,
                                "phase" to lookedUp.operation.phase.name,
                                "submitAllowed" to lookedUp.operation.submitAllowed.toString(),
                            ),
                        )
                        return CleanStageSubmitOutcome.Failed
                    }
                    is LocalOperationResult.Unresolved, null -> {
                        val lookupProblem = (lookedUp as? LocalOperationResult.Unresolved)?.problem
                        if ((lookupProblem == LocalServiceProblem.RETRY_LATER ||
                                (submitted as? LocalOperationResult.Unresolved)?.problem == LocalServiceProblem.RETRY_LATER) &&
                            submitAttempt < TRANSIENT_RETRY_BACKOFF_MILLIS.size
                        ) {
                            delay(TRANSIENT_RETRY_BACKOFF_MILLIS[submitAttempt])
                            continue
                        }
                        PosDiag.warn(
                            component = "cash.provision",
                            event = "submit_and_lookup_unresolved",
                            fields = mapOf(
                                "action" to actionName,
                                "submitProblem" to problemName,
                                "lookupProblem" to (lookupProblem?.name ?: "EXCEPTION"),
                            ),
                        )
                        return CleanStageSubmitOutcome.Failed
                    }
                }
            }
        }
    }
    return CleanStageSubmitOutcome.Failed
}

private fun pageHasConfiguredCallerCustodian(page: LocalWorkflowPage): Boolean =
    page.records.any { it.reference.kind == LocalRecordKind.CUSTODIAN && it.reference.revision != null }

private fun pageHasConfiguredCustodian(page: LocalWorkflowPage, actorId: DomainId): Boolean =
    page.records.any {
        it.reference.kind == LocalRecordKind.CUSTODIAN &&
            it.reference.id == actorId &&
            it.reference.revision != null
    }

private fun pageHasKnownDrawer(page: LocalWorkflowPage): Boolean =
    page.records.any { it.reference.kind == LocalRecordKind.DRAWER || it.reference.kind == LocalRecordKind.CASH_SESSION }

private fun pageKnownDrawerLabel(page: LocalWorkflowPage): String? =
    page.records.firstOrNull { it.reference.kind == LocalRecordKind.DRAWER }?.title?.english

internal const val DEFAULT_DRAWER_LABEL_EN: String = "Main Counter"
internal const val DEFAULT_DRAWER_LABEL_AR: String = "الصندوق الرئيسي"
internal const val DEFAULT_SAFE_LABEL_EN: String = "Main Safe"
internal const val DEFAULT_SAFE_LABEL_AR: String = "الخزنة الرئيسية"

internal fun defaultDrawerLabel(arabic: Boolean = false): String =
    if (arabic) DEFAULT_DRAWER_LABEL_AR else DEFAULT_DRAWER_LABEL_EN

internal fun defaultSafeLabel(arabic: Boolean = false): String =
    if (arabic) DEFAULT_SAFE_LABEL_AR else DEFAULT_SAFE_LABEL_EN

internal fun isAlreadyConfiguredRejection(recorded: LocalOperationResult.Recorded): Boolean =
    recorded.decision == LocalRecordedDecision.REJECTED &&
        (recorded.rejectionCode == "DUPLICATE_SOURCE_ALLOCATION" ||
            recorded.message.english.contains("DUPLICATE_SOURCE_ALLOCATION", ignoreCase = true))

/**
 * Best-effort, strictly kernel-authorized cash custodian, default counter drawer, and optional
 * branch safe provisioning.
 *
 * - Verifies `LocalWorkflow.CASH` offers `CUSTODIAN_CONFIGURE` / `DRAWER_CONFIGURE` /
 *   `SAFE_CONFIGURE` under the caller's authenticated `BranchUiSession`; skips cleanly if unauthorized.
 * - Treats `DUPLICATE_SOURCE_ALLOCATION` or existing `LocalRecordKind.DRAWER` / `SAFE` records as
 *   [CashCustodianProvisionStatus.ALREADY_CONFIGURED].
 * - Always acknowledges every recorded operation (including rejections) under `NonCancellable`
 *   so no stuck pending operation is ever left in the client journal.
 */
public suspend fun ensureCashCustodianConfigured(
    workflows: LocalWorkflowGateway,
    actorId: DomainId,
    ensureDefaultDrawer: Boolean = false,
    defaultDrawerLabel: String = DEFAULT_DRAWER_LABEL_EN,
    isFreshStore: Boolean = false,
    ensureDefaultSafe: Boolean = false,
    defaultSafeLabel: String = DEFAULT_SAFE_LABEL_EN,
): CashCustodianProvisionOutcome {
    if (workflows === com.ukkera.pos.app.UnavailableLocalWorkflows) {
        return CashCustodianProvisionOutcome(
            custodianStatus = CashCustodianProvisionStatus.SKIPPED,
            drawerStatus = CashCustodianProvisionStatus.SKIPPED,
            safeStatus = CashCustodianProvisionStatus.SKIPPED,
        )
    }
    val initialRead = try {
        workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Throwable) {
        PosDiag.warn("cash.provision", "initial_read_failed", error = failure)
        return CashCustodianProvisionOutcome(
            custodianStatus = CashCustodianProvisionStatus.FAILED,
            drawerStatus = if (ensureDefaultDrawer) CashCustodianProvisionStatus.FAILED else CashCustodianProvisionStatus.SKIPPED,
            safeStatus = if (ensureDefaultSafe) CashCustodianProvisionStatus.FAILED else CashCustodianProvisionStatus.SKIPPED,
        )
    }
    val page = when (initialRead) {
        is LocalReadResult.Available -> initialRead.page
        is LocalReadResult.Unavailable -> {
            val status = when (initialRead.problem) {
                LocalServiceProblem.DENIED -> CashCustodianProvisionStatus.UNAUTHORIZED
                LocalServiceProblem.NOT_CONFIGURED, LocalServiceProblem.NOT_IMPLEMENTED -> CashCustodianProvisionStatus.SKIPPED
                else -> CashCustodianProvisionStatus.FAILED
            }
            if (status == CashCustodianProvisionStatus.FAILED) {
                PosDiag.warn(
                    component = "cash.provision",
                    event = "initial_read_unavailable",
                    fields = mapOf("problem" to initialRead.problem.name),
                )
            }
            return CashCustodianProvisionOutcome(
                custodianStatus = status,
                drawerStatus = if (ensureDefaultDrawer) status else CashCustodianProvisionStatus.SKIPPED,
                safeStatus = if (ensureDefaultSafe) status else CashCustodianProvisionStatus.SKIPPED,
            )
        }
    }

    val canConfigureCustodian = page.forms.any { it.action == LocalAction.CUSTODIAN_CONFIGURE }
    val canConfigureDrawer = page.forms.any { it.action == LocalAction.DRAWER_CONFIGURE }
    val canConfigureSafe = page.forms.any { it.action == LocalAction.SAFE_CONFIGURE }
    var verifiedDrawerLabel: String? = pageKnownDrawerLabel(page)

    var custodianStatus = if (!canConfigureCustodian) {
        CashCustodianProvisionStatus.UNAUTHORIZED
    } else if (!isFreshStore && pageHasConfiguredCustodian(page, actorId)) {
        CashCustodianProvisionStatus.ALREADY_CONFIGURED
    } else {
        val outcome = stageSubmitAndAckCleanly(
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
            drainPendingBeforeStage = !isFreshStore,
        )
        when (outcome) {
            is CleanStageSubmitOutcome.Recorded -> when {
                outcome.result.decision == LocalRecordedDecision.APPLIED -> CashCustodianProvisionStatus.CONFIGURED
                isAlreadyConfiguredRejection(outcome.result) -> CashCustodianProvisionStatus.ALREADY_CONFIGURED
                else -> CashCustodianProvisionStatus.FAILED
            }
            is CleanStageSubmitOutcome.NotStaged -> when (outcome.problem) {
                LocalServiceProblem.DENIED -> CashCustodianProvisionStatus.UNAUTHORIZED
                else -> CashCustodianProvisionStatus.FAILED
            }
            CleanStageSubmitOutcome.Failed -> CashCustodianProvisionStatus.FAILED
        }
    }

    val effectiveDrawerLabel = defaultDrawerLabel.trim().ifEmpty { DEFAULT_DRAWER_LABEL_EN }
    var drawerStatus = if (!ensureDefaultDrawer) {
        CashCustodianProvisionStatus.SKIPPED
    } else if (!canConfigureDrawer) {
        CashCustodianProvisionStatus.UNAUTHORIZED
    } else if (!isFreshStore && pageHasKnownDrawer(page)) {
        CashCustodianProvisionStatus.ALREADY_CONFIGURED
    } else {
        var alreadyKnownFromPostRead = false
        val shouldConfigureDrawer = if (isFreshStore) {
            true
        } else if (pageHasConfiguredCallerCustodian(page)) {
            true
        } else {
            // Re-read after configuring custodian: if the caller just configured themselves,
            // LocalCashWorkflow now exposes the branch drawer list.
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
                pageHasKnownDrawer(postPage) -> {
                    verifiedDrawerLabel = pageKnownDrawerLabel(postPage) ?: verifiedDrawerLabel
                    alreadyKnownFromPostRead = true
                    false
                }
                pageHasConfiguredCallerCustodian(postPage) -> true
                else -> false
            }
        }
        if (alreadyKnownFromPostRead) {
            CashCustodianProvisionStatus.ALREADY_CONFIGURED
        } else if (!shouldConfigureDrawer) {
            CashCustodianProvisionStatus.SKIPPED
        } else {
            val drawerOutcome = stageSubmitAndAckCleanly(
                workflows = workflows,
                intent = LocalCommandIntent(
                    operationId = OperationId.random(),
                    action = LocalAction.DRAWER_CONFIGURE,
                    formVersion = 1,
                    reference = null,
                    values = listOf(
                        LocalScalarInput(LocalField.DRAWER_ID, LocalScalarValue.Identifier(DomainId.random())),
                        LocalScalarInput(LocalField.LABEL, LocalScalarValue.Text(effectiveDrawerLabel)),
                    ),
                ),
                // Always drain any RECORDED_UNACKNOWLEDGED pending op before staging DRAWER_CONFIGURE
                // so a slow/raced CUSTODIAN_CONFIGURE ACK can never cause NotStaged(RETRY_LATER).
                drainPendingBeforeStage = true,
            )
            when (drawerOutcome) {
                is CleanStageSubmitOutcome.Recorded -> when {
                    drawerOutcome.result.decision == LocalRecordedDecision.APPLIED -> {
                        verifiedDrawerLabel = effectiveDrawerLabel
                        CashCustodianProvisionStatus.CONFIGURED
                    }
                    isAlreadyConfiguredRejection(drawerOutcome.result) -> CashCustodianProvisionStatus.ALREADY_CONFIGURED
                    else -> CashCustodianProvisionStatus.FAILED
                }
                is CleanStageSubmitOutcome.NotStaged -> when (drawerOutcome.problem) {
                    LocalServiceProblem.DENIED -> CashCustodianProvisionStatus.UNAUTHORIZED
                    else -> CashCustodianProvisionStatus.FAILED
                }
                CleanStageSubmitOutcome.Failed -> CashCustodianProvisionStatus.FAILED
            }
        }
    }

    val safeStatus = if (!ensureDefaultSafe) {
        CashCustodianProvisionStatus.SKIPPED
    } else if (!canConfigureSafe) {
        CashCustodianProvisionStatus.UNAUTHORIZED
    } else {
        val existingSafe = if (isFreshStore) {
            false
        } else {
            val safesRead = try {
                workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH, search = "safes"))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            }
            (safesRead as? LocalReadResult.Available)?.page?.records?.any {
                it.reference.kind == LocalRecordKind.SAFE
            } == true
        }
        if (existingSafe) {
            CashCustodianProvisionStatus.ALREADY_CONFIGURED
        } else {
            val effectiveSafeLabel = defaultSafeLabel.trim().ifEmpty { DEFAULT_SAFE_LABEL_EN }
            val safeOutcome = stageSubmitAndAckCleanly(
                workflows = workflows,
                intent = LocalCommandIntent(
                    operationId = OperationId.random(),
                    action = LocalAction.SAFE_CONFIGURE,
                    formVersion = 1,
                    reference = null,
                    values = listOf(
                        LocalScalarInput(LocalField.CUSTODY_ID, LocalScalarValue.Identifier(DomainId.random())),
                        LocalScalarInput(LocalField.CUSTODIAN_ID, LocalScalarValue.Identifier(actorId)),
                        LocalScalarInput(LocalField.LABEL, LocalScalarValue.Text(effectiveSafeLabel)),
                    ),
                ),
                drainPendingBeforeStage = true,
            )
            when (safeOutcome) {
                is CleanStageSubmitOutcome.Recorded -> when {
                    safeOutcome.result.decision == LocalRecordedDecision.APPLIED -> CashCustodianProvisionStatus.CONFIGURED
                    isAlreadyConfiguredRejection(safeOutcome.result) -> CashCustodianProvisionStatus.ALREADY_CONFIGURED
                    else -> CashCustodianProvisionStatus.FAILED
                }
                is CleanStageSubmitOutcome.NotStaged -> when (safeOutcome.problem) {
                    LocalServiceProblem.DENIED -> CashCustodianProvisionStatus.UNAUTHORIZED
                    else -> CashCustodianProvisionStatus.FAILED
                }
                CleanStageSubmitOutcome.Failed -> CashCustodianProvisionStatus.FAILED
            }
        }
    }

    // Final readback verification whenever a mutation ran (or drawer failed) to confirm actual
    // Master state (`pageHasKnownDrawer` & `pageHasConfiguredCustodian`) and capture drawer label.
    if (custodianStatus == CashCustodianProvisionStatus.CONFIGURED ||
        drawerStatus == CashCustodianProvisionStatus.CONFIGURED ||
        drawerStatus == CashCustodianProvisionStatus.FAILED
    ) {
        val verifyRead = try {
            workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        }
        val verifyPage = (verifyRead as? LocalReadResult.Available)?.page
        if (verifyPage != null) {
            pageKnownDrawerLabel(verifyPage)?.let { verifiedDrawerLabel = it }
            if (drawerStatus == CashCustodianProvisionStatus.FAILED && pageHasKnownDrawer(verifyPage)) {
                drawerStatus = CashCustodianProvisionStatus.ALREADY_CONFIGURED
            }
            if (custodianStatus == CashCustodianProvisionStatus.FAILED && pageHasConfiguredCustodian(verifyPage, actorId)) {
                custodianStatus = CashCustodianProvisionStatus.ALREADY_CONFIGURED
            }
        }
    }

    PosDiag.info(
        component = "cash.provision",
        event = "ensure_custodian_completed",
        fields = mapOf(
            "custodianStatus" to custodianStatus.name,
            "drawerStatus" to drawerStatus.name,
            "safeStatus" to safeStatus.name,
            "ensureDefaultDrawer" to ensureDefaultDrawer.toString(),
            "ensureDefaultSafe" to ensureDefaultSafe.toString(),
            "verifiedDrawerLabel" to (verifiedDrawerLabel ?: ""),
        ),
    )
    return CashCustodianProvisionOutcome(
        custodianStatus = custodianStatus,
        drawerStatus = drawerStatus,
        safeStatus = safeStatus,
        verifiedDrawerLabel = verifiedDrawerLabel,
    )
}

/**
 * Bounded, in-process reconciliation queue recording newly enrolled/approved employee actor IDs
 * that need cash custodian provisioning on the next authorized Owner/Manager session.
 */
internal object PendingCashCustodianQueue {
    private const val MAX_SCOPES: Int = 32
    private const val MAX_ACTORS_PER_SCOPE: Int = 64

    private val lock = LocalSetupMonitor()
    private val reconcileMutex = Mutex()
    private val branchSweepMutex = Mutex()
    private val pendingByBranch = LinkedHashMap<Pair<DomainId, DomainId>, LinkedHashSet<DomainId>>()

    fun enqueue(companyId: DomainId, branchId: DomainId, actorId: DomainId) {
        withSetupLock(lock) {
            val key = companyId to branchId
            val set = pendingByBranch.getOrPut(key) {
                if (pendingByBranch.size >= MAX_SCOPES) {
                    pendingByBranch.keys.firstOrNull()?.let { pendingByBranch.remove(it) }
                }
                LinkedHashSet()
            }
            if (set.size >= MAX_ACTORS_PER_SCOPE && actorId !in set) {
                set.firstOrNull()?.let { set.remove(it) }
            }
            set.add(actorId)
        }
    }

    fun hasPending(companyId: DomainId, branchId: DomainId): Boolean = withSetupLock(lock) {
        pendingByBranch[companyId to branchId]?.isNotEmpty() == true
    }

    fun snapshot(companyId: DomainId, branchId: DomainId): Set<DomainId> = withSetupLock(lock) {
        pendingByBranch[companyId to branchId]?.toSet().orEmpty()
    }

    fun remove(companyId: DomainId, branchId: DomainId, actorId: DomainId) {
        withSetupLock(lock) {
            val key = companyId to branchId
            val set = pendingByBranch[key] ?: return@withSetupLock
            set.remove(actorId)
            if (set.isEmpty()) pendingByBranch.remove(key)
        }
    }

    fun clear(companyId: DomainId, branchId: DomainId) {
        withSetupLock(lock) {
            pendingByBranch.remove(companyId to branchId)
        }
    }

    suspend fun reconcile(
        session: BranchUiSession,
        ensureDefaultDrawer: Boolean = true,
    ): Int = reconcileMutex.withLock {
        val branchId = session.display.branchId ?: return@withLock 0
        if (!session.isCurrent() || AppArea.DRAWER !in session.display.allowedAreas) return@withLock 0
        val companyId = session.display.companyId
        val actors = snapshot(companyId, branchId)
        if (actors.isEmpty()) return@withLock 0
        // Never collide with an existing unacknowledged/pending user operation in the journal.
        val pendingResult = try {
            session.workflows.pending()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            return@withLock 0
        }
        val hasPendingWork = pendingResult !is com.ukkera.pos.app.LocalPendingResult.Available ||
            pendingResult.operations.isNotEmpty()
        if (hasPendingWork) return@withLock 0

        var reconciledCount = 0
        var drawerChecked = false
        for (actorId in actors) {
            if (!session.isCurrent()) break
            val outcome = ensureCashCustodianConfigured(
                workflows = session.workflows,
                actorId = actorId,
                ensureDefaultDrawer = ensureDefaultDrawer && !drawerChecked,
                defaultDrawerLabel = "Main Counter",
            )
            if (outcome.drawerReady) drawerChecked = true
            if (outcome.custodianReady) {
                remove(companyId, branchId, actorId)
                reconciledCount++
            } else if (outcome.custodianStatus == CashCustodianProvisionStatus.UNAUTHORIZED) {
                // Caller lacks CASH_CONFIGURE; keep queued for the next Owner/Manager sign-in.
                break
            }
        }
        reconciledCount
    }

    suspend fun reconcileMissingBranchAccounts(
        administration: LocalAdministrationUiGateway,
        workflows: LocalWorkflowGateway,
        isSessionCurrent: () -> Boolean,
        companyId: DomainId?,
        branchId: DomainId?,
        maxAccounts: Int,
    ): Int {
        if (!administration.configured || workflows === com.ukkera.pos.app.UnavailableLocalWorkflows || !isSessionCurrent()) {
            return 0
        }
        // Single-flight across concurrent callers so overlapping sign-ins never race or queue sweeps.
        if (!branchSweepMutex.tryLock()) return 0
        try {
            return reconcileMutex.withLock {
                if (!isSessionCurrent()) return@withLock 0
                val initialPending = try {
                    workflows.pending()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    return@withLock 0
                }
                if (initialPending !is com.ukkera.pos.app.LocalPendingResult.Available || initialPending.operations.isNotEmpty()) {
                    return@withLock 0
                }

                // 1. Read configured custodian IDs (bounded pagination) and verify CUSTODIAN_CONFIGURE capability.
                val knownCustodianIds = HashSet<DomainId>()
                var cursor: String? = null
                var pagesRead = 0
                var canConfigureCustodian = false
                do {
                    if (!isSessionCurrent()) return@withLock 0
                    val cashRead = try {
                        workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH, search = "custodians", cursor = cursor))
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Throwable) {
                        PosDiag.warn("cash.provision", "branch_sweep_custodian_read_failed", error = failure)
                        return@withLock 0
                    }
                    val page = (cashRead as? LocalReadResult.Available)?.page ?: return@withLock 0
                    if (pagesRead == 0) {
                        canConfigureCustodian = page.forms.any { it.action == LocalAction.CUSTODIAN_CONFIGURE }
                        if (!canConfigureCustodian) return@withLock 0
                    }
                    for (record in page.records) {
                        if (record.reference.kind == LocalRecordKind.CUSTODIAN && record.reference.revision != null) {
                            knownCustodianIds += record.reference.id
                        }
                    }
                    cursor = page.nextCursor
                    pagesRead++
                } while (cursor != null && pagesRead < 8)

                // 2. Read up to maxAccounts branch accounts (bounded to at most 2 directory pages of 32).
                val accountCap = maxAccounts.coerceIn(1, 50)
                val accounts = ArrayList<com.ukkera.pos.security.LocalAccountSummary>(accountCap)
                var accountCursor: com.ukkera.pos.security.LocalAdministrationCursor? = null
                var accountPagesRead = 0
                while (accounts.size < accountCap && accountPagesRead < 2) {
                    if (!isSessionCurrent()) return@withLock 0
                    val remaining = (accountCap - accounts.size).coerceAtMost(32)
                    val adminRead = try {
                        administration.read(
                            LocalAdministrationQuery(
                                directory = LocalAdministrationDirectory.ACCOUNTS,
                                cursor = accountCursor,
                                pageSize = remaining,
                            ),
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Throwable) {
                        PosDiag.warn("cash.provision", "branch_sweep_accounts_read_failed", error = failure)
                        return@withLock 0
                    }
                    val view = (adminRead as? LocalAdministrationReadResult.Available)?.view ?: break
                    accounts.addAll(view.accounts)
                    accountCursor = view.next
                    accountPagesRead++
                    if (accountCursor == null) break
                }

                // 3. Reconcile any enabled employee lacking a custodian whose active policy grants cash/sales collection.
                var reconciledCount = 0
                for (account in accounts) {
                    if (!isSessionCurrent()) break
                    if (!account.enabled || account.actorId in knownCustodianIds) continue
                    val detailRead = try {
                        administration.read(
                            LocalAdministrationQuery(
                                directory = LocalAdministrationDirectory.ACCOUNTS,
                                targetId = account.actorId,
                            ),
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Throwable) {
                        PosDiag.warn("cash.provision", "branch_sweep_detail_read_failed", error = failure)
                        continue
                    }
                    val detail = (detailRead as? LocalAdministrationReadResult.Available)?.view?.accountDetail ?: continue
                    if (!detail.account.enabled) continue
                    val deniedPermissions = detail.policy.grants
                        .filter { it.effect == com.ukkera.pos.security.GrantEffect.DENY }
                        .mapTo(HashSet()) { it.permission }
                    val effectiveAllowedActions = detail.policy.grants
                        .filter { it.effect == com.ukkera.pos.security.GrantEffect.ALLOW && it.permission !in deniedPermissions }
                        .map { it.permission.action }
                    if (!actionsNeedCashCustody(effectiveAllowedActions)) continue

                    val pendingBeforeStage = try {
                        workflows.pending()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Throwable) {
                        break
                    }
                    if (pendingBeforeStage !is com.ukkera.pos.app.LocalPendingResult.Available ||
                        pendingBeforeStage.operations.isNotEmpty()
                    ) {
                        break
                    }

                    val outcome = ensureCashCustodianConfigured(
                        workflows = workflows,
                        actorId = account.actorId,
                        ensureDefaultDrawer = false,
                    )
                    if (outcome.custodianReady) {
                        knownCustodianIds += account.actorId
                        if (companyId != null && branchId != null) {
                            remove(companyId, branchId, account.actorId)
                        }
                        if (outcome.custodianStatus == CashCustodianProvisionStatus.CONFIGURED) {
                            reconciledCount++
                        }
                    } else if (outcome.custodianStatus == CashCustodianProvisionStatus.UNAUTHORIZED) {
                        break
                    }
                }
                if (reconciledCount > 0) {
                    PosDiag.info(
                        component = "cash.provision",
                        event = "branch_custodian_sweep_completed",
                        fields = mapOf("reconciledCount" to reconciledCount.toString()),
                    )
                }
                reconciledCount
            }
        } finally {
            branchSweepMutex.unlock()
        }
    }
}

/**
 * Reconciles any queued newly-enrolled/approved employees for [session]'s branch using the
 * caller's authenticated, kernel-authorized [BranchUiSession]. Returns the count of actors
 * confirmed configured (either newly configured or already configured).
 */
public suspend fun reconcilePendingCashCustodians(
    session: BranchUiSession,
    ensureDefaultDrawer: Boolean = true,
): Int = PendingCashCustodianQueue.reconcile(session, ensureDefaultDrawer)

/**
 * Idempotent, bounded, single-flight background reconciliation that scans active branch accounts
 * (up to [maxAccounts]) and configures missing cash custodians for enabled employees whose active
 * policy grants cash/sales collection. Recovers employees whose in-memory queue entry was lost
 * across a Master restart without blocking sign-in or leaving pending operations behind.
 */
public suspend fun reconcileMissingBranchCashCustodians(
    administration: LocalAdministrationUiGateway,
    workflows: LocalWorkflowGateway,
    isSessionCurrent: () -> Boolean = { true },
    companyId: DomainId? = null,
    branchId: DomainId? = null,
    maxAccounts: Int = 50,
): Int = PendingCashCustodianQueue.reconcileMissingBranchAccounts(
    administration = administration,
    workflows = workflows,
    isSessionCurrent = isSessionCurrent,
    companyId = companyId,
    branchId = branchId,
    maxAccounts = maxAccounts,
)

public suspend fun reconcileMissingBranchCashCustodians(
    session: BranchUiSession,
    maxAccounts: Int = 50,
): Int {
    val branchId = session.display.branchId ?: return 0
    if (!session.isCurrent() ||
        AppArea.DRAWER !in session.display.allowedAreas ||
        AppArea.PEOPLE !in session.display.allowedAreas
    ) return 0
    return reconcileMissingBranchCashCustodians(
        administration = session.administration,
        workflows = session.workflows,
        isSessionCurrent = session::isCurrent,
        companyId = session.display.companyId,
        branchId = branchId,
        maxAccounts = maxAccounts,
    )
}
