package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.LocalAcknowledgementResult
import com.ukkera.pos.app.LocalAction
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
import com.ukkera.pos.security.GrantEffect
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
) {
    public val custodianReady: Boolean
        get() = custodianStatus == CashCustodianProvisionStatus.CONFIGURED ||
            custodianStatus == CashCustodianProvisionStatus.ALREADY_CONFIGURED

    public val drawerReady: Boolean
        get() = drawerStatus == CashCustodianProvisionStatus.CONFIGURED ||
            drawerStatus == CashCustodianProvisionStatus.ALREADY_CONFIGURED
}

private val CASH_CUSTODY_ACTIONS: Set<SecurityAction> = setOf(
    SecurityAction.CASH_OPEN,
    SecurityAction.CASH_READ,
    SecurityAction.ORDER_CREATE,
    SecurityAction.CASH_CONFIGURE,
)

internal fun actionsNeedCashCustody(actions: Collection<SecurityAction>): Boolean =
    actions.any { it in CASH_CUSTODY_ACTIONS }

private sealed interface CleanStageSubmitOutcome {
    data class Recorded(val result: LocalOperationResult.Recorded) : CleanStageSubmitOutcome
    data class NotStaged(val problem: LocalServiceProblem) : CleanStageSubmitOutcome
    data object Failed : CleanStageSubmitOutcome
}

private const val ACK_CLEANUP_TIMEOUT_MILLIS: Long = 2_000L

private suspend fun acknowledgeCleanly(
    workflows: LocalWorkflowGateway,
    operationId: OperationId,
): Boolean {
    repeat(2) { attempt ->
        try {
            when (workflows.acknowledgeRecorded(operationId)) {
                is LocalAcknowledgementResult.Acknowledged -> return true
                is LocalAcknowledgementResult.Unresolved -> Unit
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            // Best-effort retry once below.
        }
        if (attempt == 0) delay(150L)
    }
    return false
}

private suspend fun stageSubmitAndAckCleanly(
    workflows: LocalWorkflowGateway,
    intent: LocalCommandIntent,
): CleanStageSubmitOutcome {
    val staged = try {
        workflows.stage(intent)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Throwable) {
        PosDiag.warn("cash.provision", "stage_failed", fields = mapOf("action" to intent.action.name), error = failure)
        return CleanStageSubmitOutcome.Failed
    }
    return when (staged) {
        is LocalStageResult.NotStaged -> CleanStageSubmitOutcome.NotStaged(staged.problem)
        is LocalStageResult.Uncertain -> CleanStageSubmitOutcome.Failed
        is LocalStageResult.Staged -> {
            val opId = staged.operation.operationId
            val submitted = try {
                workflows.submit(opId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                PosDiag.warn("cash.provision", "submit_failed", fields = mapOf("action" to intent.action.name), error = failure)
                return CleanStageSubmitOutcome.Failed
            }
            when (submitted) {
                is LocalOperationResult.Recorded -> {
                    withContext(NonCancellable) {
                        withTimeoutOrNull(ACK_CLEANUP_TIMEOUT_MILLIS) {
                            acknowledgeCleanly(workflows, submitted.operationId)
                        }
                    }
                    CleanStageSubmitOutcome.Recorded(submitted)
                }
                is LocalOperationResult.Pending -> {
                    if (submitted.operation.phase == LocalPendingPhase.RECORDED_UNACKNOWLEDGED) {
                        withContext(NonCancellable) {
                            withTimeoutOrNull(ACK_CLEANUP_TIMEOUT_MILLIS) {
                                acknowledgeCleanly(workflows, submitted.operation.operationId)
                            }
                        }
                    }
                    CleanStageSubmitOutcome.Failed
                }
                is LocalOperationResult.Unresolved -> {
                    val lookedUp = try {
                        workflows.lookup(opId)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Throwable) {
                        null
                    }
                    if (lookedUp is LocalOperationResult.Recorded) {
                        withContext(NonCancellable) {
                            withTimeoutOrNull(ACK_CLEANUP_TIMEOUT_MILLIS) {
                                acknowledgeCleanly(workflows, lookedUp.operationId)
                            }
                        }
                        CleanStageSubmitOutcome.Recorded(lookedUp)
                    } else {
                        CleanStageSubmitOutcome.Failed
                    }
                }
            }
        }
    }
}

private fun pageHasConfiguredCallerCustodian(page: LocalWorkflowPage): Boolean =
    page.records.any { it.reference.kind == LocalRecordKind.CUSTODIAN && it.reference.revision != null }

private fun pageHasKnownDrawer(page: LocalWorkflowPage): Boolean =
    page.records.any { it.reference.kind == LocalRecordKind.DRAWER || it.reference.kind == LocalRecordKind.CASH_SESSION }

private fun isAlreadyConfiguredRejection(recorded: LocalOperationResult.Recorded): Boolean =
    recorded.decision == LocalRecordedDecision.REJECTED &&
        recorded.message.english.contains("DUPLICATE_SOURCE_ALLOCATION", ignoreCase = true)

/**
 * Best-effort, strictly kernel-authorized cash custodian and default counter drawer provisioning.
 *
 * - Verifies `LocalWorkflow.CASH` offers `CUSTODIAN_CONFIGURE` / `DRAWER_CONFIGURE` under the
 *   caller's authenticated `BranchUiSession`; skips cleanly if unauthorized.
 * - Treats `DUPLICATE_SOURCE_ALLOCATION` or existing `LocalRecordKind.DRAWER` records as
 *   [CashCustodianProvisionStatus.ALREADY_CONFIGURED].
 * - Always acknowledges every recorded operation (including rejections) so no stuck pending
 *   operation is ever left in the client journal.
 */
public suspend fun ensureCashCustodianConfigured(
    workflows: LocalWorkflowGateway,
    actorId: DomainId,
    ensureDefaultDrawer: Boolean = false,
    defaultDrawerLabel: String = "Main Counter",
    isFreshStore: Boolean = false,
): CashCustodianProvisionOutcome {
    if (workflows === com.ukkera.pos.app.UnavailableLocalWorkflows) {
        return CashCustodianProvisionOutcome(
            custodianStatus = CashCustodianProvisionStatus.SKIPPED,
            drawerStatus = CashCustodianProvisionStatus.SKIPPED,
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
            return CashCustodianProvisionOutcome(
                custodianStatus = status,
                drawerStatus = if (ensureDefaultDrawer) status else CashCustodianProvisionStatus.SKIPPED,
            )
        }
    }

    val canConfigureCustodian = page.forms.any { it.action == LocalAction.CUSTODIAN_CONFIGURE }
    val canConfigureDrawer = page.forms.any { it.action == LocalAction.DRAWER_CONFIGURE }

    val custodianStatus = if (!canConfigureCustodian) {
        CashCustodianProvisionStatus.UNAUTHORIZED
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

    val drawerStatus = if (!ensureDefaultDrawer) {
        CashCustodianProvisionStatus.SKIPPED
    } else if (!canConfigureDrawer) {
        CashCustodianProvisionStatus.UNAUTHORIZED
    } else if (!isFreshStore && pageHasKnownDrawer(page)) {
        CashCustodianProvisionStatus.ALREADY_CONFIGURED
    } else {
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
                    return CashCustodianProvisionOutcome(
                        custodianStatus = custodianStatus,
                        drawerStatus = CashCustodianProvisionStatus.ALREADY_CONFIGURED,
                    )
                }
                pageHasConfiguredCallerCustodian(postPage) -> true
                else -> false
            }
        }
        if (!shouldConfigureDrawer) {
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
                        LocalScalarInput(LocalField.LABEL, LocalScalarValue.Text(defaultDrawerLabel.trim().ifEmpty { "Main Counter" })),
                    ),
                ),
            )
            when (drawerOutcome) {
                is CleanStageSubmitOutcome.Recorded -> when {
                    drawerOutcome.result.decision == LocalRecordedDecision.APPLIED -> CashCustodianProvisionStatus.CONFIGURED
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

    PosDiag.info(
        component = "cash.provision",
        event = "ensure_custodian_completed",
        fields = mapOf(
            "custodianStatus" to custodianStatus.name,
            "drawerStatus" to drawerStatus.name,
            "ensureDefaultDrawer" to ensureDefaultDrawer.toString(),
        ),
    )
    return CashCustodianProvisionOutcome(
        custodianStatus = custodianStatus,
        drawerStatus = drawerStatus,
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
    private val pendingByBranch = LinkedHashMap<Pair<DomainId, DomainId>, LinkedHashSet<DomainId>>()
    private val confirmedByBranch = LinkedHashMap<Pair<DomainId, DomainId>, LinkedHashSet<DomainId>>()

    fun enqueue(companyId: DomainId, branchId: DomainId, actorId: DomainId) {
        withSetupLock(lock) {
            val key = companyId to branchId
            confirmedByBranch[key]?.remove(actorId)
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

    private fun markConfirmed(companyId: DomainId, branchId: DomainId, actorId: DomainId) {
        withSetupLock(lock) {
            val key = companyId to branchId
            val set = confirmedByBranch.getOrPut(key) {
                if (confirmedByBranch.size >= MAX_SCOPES) {
                    confirmedByBranch.keys.firstOrNull()?.let { confirmedByBranch.remove(it) }
                }
                LinkedHashSet()
            }
            if (set.size >= MAX_ACTORS_PER_SCOPE && actorId !in set) {
                set.firstOrNull()?.let { set.remove(it) }
            }
            set.add(actorId)
        }
    }

    private fun confirmedSnapshot(companyId: DomainId, branchId: DomainId): Set<DomainId> = withSetupLock(lock) {
        confirmedByBranch[companyId to branchId]?.toSet().orEmpty()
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
            confirmedByBranch.remove(companyId to branchId)
        }
    }

    private suspend fun discoverUnconfirmedCashCapableDirectoryActors(
        session: BranchUiSession,
        alreadyQueued: Set<DomainId>,
        alreadyConfirmed: Set<DomainId>,
    ): List<DomainId> {
        if (!session.administration.configured) return emptyList()
        val accountsResult = try {
            session.administration.read(
                LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS, pageSize = 32),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            return emptyList()
        }
        val accounts = (accountsResult as? LocalAdministrationReadResult.Available)?.view?.accounts ?: return emptyList()
        val discovered = ArrayList<DomainId>()
        for (account in accounts) {
            if (!session.isCurrent()) break
            if (!account.enabled || !account.credentialPresent) continue
            if (account.actorId in alreadyQueued || account.actorId in alreadyConfirmed) continue
            val detailResult = try {
                session.administration.read(
                    LocalAdministrationQuery(
                        directory = LocalAdministrationDirectory.ACCOUNTS,
                        targetId = account.actorId,
                    ),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                continue
            }
            val grants = (detailResult as? LocalAdministrationReadResult.Available)
                ?.view?.accountDetail?.policy?.grants
                ?: continue
            val allowedActions = grants.filter { it.effect == GrantEffect.ALLOW }.map { it.permission.action }
            if (actionsNeedCashCustody(allowedActions)) {
                discovered += account.actorId
            }
        }
        return discovered
    }

    suspend fun reconcile(
        session: BranchUiSession,
        ensureDefaultDrawer: Boolean = true,
    ): Int = reconcileMutex.withLock {
        val branchId = session.display.branchId ?: return@withLock 0
        if (!session.isCurrent() || AppArea.DRAWER !in session.display.allowedAreas) return@withLock 0
        val companyId = session.display.companyId
        val queuedActors = snapshot(companyId, branchId)
        val confirmedActors = confirmedSnapshot(companyId, branchId)
        val directoryActors = discoverUnconfirmedCashCapableDirectoryActors(
            session = session,
            alreadyQueued = queuedActors,
            alreadyConfirmed = confirmedActors,
        )
        val actors = LinkedHashSet<DomainId>(queuedActors.size + directoryActors.size).apply {
            addAll(queuedActors)
            addAll(directoryActors)
        }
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
                markConfirmed(companyId, branchId, actorId)
                reconciledCount++
            } else if (outcome.custodianStatus == CashCustodianProvisionStatus.UNAUTHORIZED) {
                // Caller lacks CASH_CONFIGURE; keep queued for the next Owner/Manager sign-in.
                break
            }
        }
        reconciledCount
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
