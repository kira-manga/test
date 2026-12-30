package com.ukkera.pos.app

import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.types.OperationId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.PosUiNoticeCodes
import com.ukkera.pos.app.ui.posLocalText

/**
 * Composed setup-closure presentation. Manifests held here are explicit operator input for the
 * current entry; completed checkpoint facts are always reloaded from the protected production
 * read. A lost mutation reply retains its original operation ID and is recovered through the
 * durable client journal, never by minting a replacement ID.
 */
internal data class LocalSetupClosureState(
    val availability: LocalSetupClosureAvailability,
    val busy: Boolean = false,
    val result: LocalSetupResultView? = null,
    val resultProblem: LocalServiceProblem? = null,
    val checkpointsLoaded: Boolean = false,
    val checkpoints: LocalSetupCheckpointView? = null,
    val checkpointProblem: LocalServiceProblem? = null,
    val pending: List<LocalSetupPendingView> = emptyList(),
    val pendingProblem: LocalServiceProblem? = null,
    val lastProblem: LocalServiceProblem? = null,
    val lastRecorded: LocalSetupMutationResult.Recorded? = null,
    val lastMessage: LocalText? = null,
    val acknowledgeOperation: OperationId? = null,
    val goLiveOperation: OperationId? = null,
    val configurationOperation: OperationId? = null,
    val catalogRowOperation: OperationId? = null,
    val catalogCompleteOperation: OperationId? = null,
    val openingStockOperation: OperationId? = null,
    val openingFloatOperation: OperationId? = null,
    val openingCompleteOperation: OperationId? = null,
    val catalogRows: List<LocalSetupCatalogRow> = emptyList(),
    val openingStockRows: List<LocalSetupOpeningStockRow> = emptyList(),
    val openingFloatRows: List<LocalSetupOpeningFloatRow> = emptyList(),
) {
    val canMutate: Boolean get() = availability == LocalSetupClosureAvailability.AVAILABLE && !busy
    val allPrerequisitesSettled: Boolean
        get() = result?.prerequisites?.let { values -> values.isNotEmpty() && values.all { it.settled } } == true
}

internal class LocalSetupClosureController(
    private val runtime: UkkeraRuntime,
    private val session: BranchUiSession,
    private val owner: NavigationToken,
    private val scope: CoroutineScope,
) {
    private val attachmentKey = session.attachmentKey
    private val gateway = session.setupClosure
    private val mutableState = MutableStateFlow(LocalSetupClosureState(availability = gateway.availability()))
    val state: StateFlow<LocalSetupClosureState> = mutableState.asStateFlow()
    private var activated = false
    private var closed = false
    private var activation = 0L
    private var work: Job? = null

    fun activate(token: NavigationToken, checkpointsOnly: Boolean = false) {
        if (closed || activated || !owns(token)) return
        activated = true
        activation++
        if (checkpointsOnly) loadCheckpoints(token) else refresh(token)
    }

    /** Retire private projections immediately. Durable requests remain in the client journal;
     * retain only their already selected IDs for same-controller recovery after reactivation. */
    fun deactivate() {
        activated = false
        activation++
        val pendingWork = work
        work = null
        mutableState.update { previous ->
            LocalSetupClosureState(
                availability = previous.availability,
                acknowledgeOperation = previous.acknowledgeOperation,
                goLiveOperation = previous.goLiveOperation,
                configurationOperation = previous.configurationOperation,
                catalogRowOperation = previous.catalogRowOperation,
                catalogCompleteOperation = previous.catalogCompleteOperation,
                openingStockOperation = previous.openingStockOperation,
                openingFloatOperation = previous.openingFloatOperation,
                openingCompleteOperation = previous.openingCompleteOperation,
            )
        }
        pendingWork?.cancel()
    }

    fun close() {
        closed = true
        deactivate()
    }

    fun refresh(token: NavigationToken) = launch(token) {
        loadResultLocked(token)
        loadPendingLocked(token)
    }

    fun loadCheckpoints(token: NavigationToken) = launch(token) {
        loadCheckpointsLocked(token)
    }

    fun acknowledge(token: NavigationToken) {
        if (!current(token) || state.value.busy) return
        val operation = state.value.acknowledgeOperation ?: OperationId.random()
        launch(token) {
            mutableState.update { it.copy(acknowledgeOperation = operation) }
            when (val result = observe(token) { gateway.acknowledge(operation) }) {
                is LocalSetupMutationResult.Recorded -> adoptRecovery(token, result)
                is LocalSetupMutationResult.Pending -> mutableState.update {
                    it.copy(acknowledgeOperation = operation, lastMessage = sameOriginalMessage())
                }
                is LocalSetupMutationResult.NotStaged -> mutableState.update {
                    it.copy(acknowledgeOperation = null, lastProblem = result.problem)
                }
                is LocalSetupMutationResult.Unresolved -> mutableState.update {
                    it.copy(acknowledgeOperation = operation, lastProblem = result.problem)
                }
            }
            if (current(token)) runtime.notifyPendingChanged()
        }
    }

    fun goLive(token: NavigationToken) {
        if (!current(token) || state.value.busy) return
        if (!state.value.allPrerequisitesSettled && state.value.goLiveOperation == null) {
            com.ukkera.pos.diagnostics.PosDiag.warn(
                component = "setup.closure",
                event = "go_live_blocked_prerequisites",
                fields = mapOf("code" to PosUiNoticeCodes.SET_PREREQUISITES_PENDING),
            )
            return
        }
        val operation = state.value.goLiveOperation ?: OperationId.random()
        launch(token) {
            mutableState.update { it.copy(goLiveOperation = operation) }
            when (val result = observe(token) { gateway.goLive(operation) }) {
                is LocalSetupMutationResult.Recorded -> adoptRecovery(token, result)
                is LocalSetupMutationResult.Pending -> mutableState.update {
                    it.copy(goLiveOperation = operation, lastMessage = sameOriginalMessage())
                }
                is LocalSetupMutationResult.NotStaged -> mutableState.update {
                    it.copy(goLiveOperation = null, lastProblem = result.problem)
                }
                is LocalSetupMutationResult.Unresolved -> mutableState.update {
                    it.copy(goLiveOperation = operation, lastProblem = result.problem)
                }
            }
            if (current(token)) runtime.notifyPendingChanged()
        }
    }

    fun configure(token: NavigationToken, input: LocalSetupConfigurationInput) {
        if (!current(token) || state.value.busy) return
        val operation = state.value.configurationOperation ?: OperationId.random()
        launch(token) {
            mutableState.update { it.copy(configurationOperation = operation) }
            when (val result = observe(token) { gateway.configure(operation, input) }) {
                is LocalSetupMutationResult.Recorded -> adoptRecovery(token, result)
                is LocalSetupMutationResult.Pending -> mutableState.update {
                    it.copy(configurationOperation = operation, lastMessage = sameOriginalMessage())
                }
                is LocalSetupMutationResult.NotStaged -> mutableState.update {
                    it.copy(configurationOperation = null, lastProblem = result.problem)
                }
                is LocalSetupMutationResult.Unresolved -> mutableState.update {
                    it.copy(configurationOperation = operation, lastProblem = result.problem)
                }
            }
            if (current(token)) runtime.notifyPendingChanged()
        }
    }

    fun recordCatalogRow(token: NavigationToken, row: LocalSetupCatalogRow) {
        if (!current(token) || state.value.busy) return
        if (state.value.catalogRows.any { it.sourceId == row.sourceId } ||
            state.value.catalogRows.size >= LOCAL_SETUP_MAX_MANIFEST_ROWS) {
            mutableState.update { it.copy(lastProblem = LocalServiceProblem.INVALID_INPUT) }
            return
        }
        val operation = state.value.catalogRowOperation ?: OperationId.random()
        launch(token) {
            mutableState.update { it.copy(catalogRowOperation = operation) }
            when (val result = observe(token) { gateway.recordCatalogRow(operation, row) }) {
                is LocalSetupMutationResult.Recorded -> adoptRecovery(token, result)
                is LocalSetupMutationResult.Pending -> mutableState.update {
                    it.copy(catalogRowOperation = operation, lastMessage = sameOriginalMessage())
                }
                is LocalSetupMutationResult.NotStaged -> mutableState.update {
                    it.copy(catalogRowOperation = null, lastProblem = result.problem)
                }
                is LocalSetupMutationResult.Unresolved -> mutableState.update {
                    it.copy(catalogRowOperation = operation, lastProblem = result.problem)
                }
            }
            if (current(token)) runtime.notifyPendingChanged()
        }
    }

    /** Add an already retained row reference to the completion manifest without dispatching. */
    fun addCatalogReference(token: NavigationToken, row: LocalSetupCatalogRow) {
        if (!current(token)) return
        mutableState.update { current ->
            if (!current.canMutate) current
            else if (current.catalogRows.size >= LOCAL_SETUP_MAX_MANIFEST_ROWS ||
                current.catalogRows.any { it.sourceId == row.sourceId }
            ) {
                com.ukkera.pos.diagnostics.PosDiag.warn(
                    component = "setup.closure",
                    event = "catalog_reference_rejected",
                    fields = mapOf("code" to PosUiNoticeCodes.SET_DUPLICATE_OR_FULL, "size" to current.catalogRows.size.toString()),
                )
                current.copy(lastProblem = LocalServiceProblem.INVALID_INPUT)
            } else current.copy(catalogRows = current.catalogRows + row)
        }
    }

    fun removeCatalogRow(token: NavigationToken, sourceId: com.ukkera.pos.types.DomainId) {
        if (!current(token)) return
        mutableState.update { current ->
            if (!current.canMutate) current
            else current.copy(catalogRows = current.catalogRows.filterNot { it.sourceId == sourceId })
        }
    }

    fun completeCatalogImport(token: NavigationToken, explicitNoImport: Boolean) {
        if (!current(token) || state.value.busy) return
        val input = try {
            LocalSetupCatalogCompletionInput(explicitNoImport, if (explicitNoImport) emptyList() else state.value.catalogRows)
        } catch (_: IllegalArgumentException) {
            mutableState.update { it.copy(lastProblem = LocalServiceProblem.INVALID_INPUT) }
            return
        }
        val operation = state.value.catalogCompleteOperation ?: OperationId.random()
        launch(token) {
            mutableState.update { it.copy(catalogCompleteOperation = operation) }
            when (val result = observe(token) { gateway.completeCatalogImport(operation, input) }) {
                is LocalSetupMutationResult.Recorded -> adoptRecovery(token, result)
                is LocalSetupMutationResult.Pending -> mutableState.update {
                    it.copy(catalogCompleteOperation = operation, lastMessage = sameOriginalMessage())
                }
                is LocalSetupMutationResult.NotStaged -> mutableState.update {
                    it.copy(catalogCompleteOperation = null, lastProblem = result.problem)
                }
                is LocalSetupMutationResult.Unresolved -> mutableState.update {
                    it.copy(catalogCompleteOperation = operation, lastProblem = result.problem)
                }
            }
            if (current(token)) runtime.notifyPendingChanged()
        }
    }

    fun recordOpeningStockRow(token: NavigationToken, row: LocalSetupOpeningStockRow) {
        if (!current(token) || state.value.busy) return
        if (state.value.openingStockRows.any { it.sourceId == row.sourceId } ||
            state.value.openingStockRows.size >= LOCAL_SETUP_MAX_MANIFEST_ROWS) {
            mutableState.update { it.copy(lastProblem = LocalServiceProblem.INVALID_INPUT) }
            return
        }
        val operation = state.value.openingStockOperation ?: OperationId.random()
        launch(token) {
            mutableState.update { it.copy(openingStockOperation = operation) }
            when (val result = observe(token) { gateway.recordOpeningStockRow(operation, row) }) {
                is LocalSetupMutationResult.Recorded -> adoptRecovery(token, result)
                is LocalSetupMutationResult.Pending -> mutableState.update {
                    it.copy(openingStockOperation = operation, lastMessage = sameOriginalMessage())
                }
                is LocalSetupMutationResult.NotStaged -> mutableState.update {
                    it.copy(openingStockOperation = null, lastProblem = result.problem)
                }
                is LocalSetupMutationResult.Unresolved -> mutableState.update {
                    it.copy(openingStockOperation = operation, lastProblem = result.problem)
                }
            }
            if (current(token)) runtime.notifyPendingChanged()
        }
    }

    fun addOpeningStockReference(token: NavigationToken, row: LocalSetupOpeningStockRow) {
        if (!current(token)) return
        mutableState.update { current ->
            if (!current.canMutate) current
            else if (current.openingStockRows.size >= LOCAL_SETUP_MAX_MANIFEST_ROWS ||
                current.openingStockRows.any { it.sourceId == row.sourceId }
            ) {
                com.ukkera.pos.diagnostics.PosDiag.warn(
                    component = "setup.closure",
                    event = "opening_stock_reference_rejected",
                    fields = mapOf("code" to PosUiNoticeCodes.SET_DUPLICATE_OR_FULL, "size" to current.openingStockRows.size.toString()),
                )
                current.copy(lastProblem = LocalServiceProblem.INVALID_INPUT)
            } else current.copy(openingStockRows = current.openingStockRows + row)
        }
    }

    fun recordOpeningFloatRow(token: NavigationToken, row: LocalSetupOpeningFloatRow) {
        if (!current(token) || state.value.busy) return
        if (state.value.openingFloatRows.any { it.sourceId == row.sourceId } ||
            state.value.openingFloatRows.size >= LOCAL_SETUP_MAX_MANIFEST_ROWS) {
            mutableState.update { it.copy(lastProblem = LocalServiceProblem.INVALID_INPUT) }
            return
        }
        val operation = state.value.openingFloatOperation ?: OperationId.random()
        launch(token) {
            mutableState.update { it.copy(openingFloatOperation = operation) }
            when (val result = observe(token) { gateway.recordOpeningFloatRow(operation, row) }) {
                is LocalSetupMutationResult.Recorded -> adoptRecovery(token, result)
                is LocalSetupMutationResult.Pending -> mutableState.update {
                    it.copy(openingFloatOperation = operation, lastMessage = sameOriginalMessage())
                }
                is LocalSetupMutationResult.NotStaged -> mutableState.update {
                    it.copy(openingFloatOperation = null, lastProblem = result.problem)
                }
                is LocalSetupMutationResult.Unresolved -> mutableState.update {
                    it.copy(openingFloatOperation = operation, lastProblem = result.problem)
                }
            }
            if (current(token)) runtime.notifyPendingChanged()
        }
    }

    fun addOpeningFloatReference(token: NavigationToken, row: LocalSetupOpeningFloatRow) {
        if (!current(token)) return
        mutableState.update { current ->
            if (!current.canMutate) current
            else if (current.openingFloatRows.size >= LOCAL_SETUP_MAX_MANIFEST_ROWS ||
                current.openingFloatRows.any { it.sourceId == row.sourceId }
            ) {
                com.ukkera.pos.diagnostics.PosDiag.warn(
                    component = "setup.closure",
                    event = "opening_float_reference_rejected",
                    fields = mapOf("code" to PosUiNoticeCodes.SET_DUPLICATE_OR_FULL, "size" to current.openingFloatRows.size.toString()),
                )
                current.copy(lastProblem = LocalServiceProblem.INVALID_INPUT)
            } else current.copy(openingFloatRows = current.openingFloatRows + row)
        }
    }

    fun removeOpeningStockRow(token: NavigationToken, sourceId: com.ukkera.pos.types.DomainId) {
        if (!current(token)) return
        mutableState.update { current ->
            if (!current.canMutate) current
            else current.copy(openingStockRows = current.openingStockRows.filterNot { it.sourceId == sourceId })
        }
    }

    fun removeOpeningFloatRow(token: NavigationToken, sourceId: com.ukkera.pos.types.DomainId) {
        if (!current(token)) return
        mutableState.update { current ->
            if (!current.canMutate) current
            else current.copy(openingFloatRows = current.openingFloatRows.filterNot { it.sourceId == sourceId })
        }
    }

    fun completeOpening(token: NavigationToken, stockExplicitZero: Boolean, floatExplicitZero: Boolean) {
        if (!current(token) || state.value.busy) return
        val input = try {
            LocalSetupOpeningCompletionInput(
                stockExplicitZero = stockExplicitZero,
                stockRows = if (stockExplicitZero) emptyList() else state.value.openingStockRows,
                floatExplicitZero = floatExplicitZero,
                floatRows = if (floatExplicitZero) emptyList() else state.value.openingFloatRows,
            )
        } catch (_: IllegalArgumentException) {
            mutableState.update { it.copy(lastProblem = LocalServiceProblem.INVALID_INPUT) }
            return
        }
        val operation = state.value.openingCompleteOperation ?: OperationId.random()
        launch(token) {
            mutableState.update { it.copy(openingCompleteOperation = operation) }
            when (val result = observe(token) { gateway.completeOpening(operation, input) }) {
                is LocalSetupMutationResult.Recorded -> adoptRecovery(token, result)
                is LocalSetupMutationResult.Pending -> mutableState.update {
                    it.copy(openingCompleteOperation = operation, lastMessage = sameOriginalMessage())
                }
                is LocalSetupMutationResult.NotStaged -> mutableState.update {
                    it.copy(openingCompleteOperation = null, lastProblem = result.problem)
                }
                is LocalSetupMutationResult.Unresolved -> mutableState.update {
                    it.copy(openingCompleteOperation = operation, lastProblem = result.problem)
                }
            }
            if (current(token)) runtime.notifyPendingChanged()
        }
    }

    fun lookup(token: NavigationToken, operationId: OperationId) = launch(token) {
        adoptRecovery(token, observe(token) { gateway.lookup(operationId) })
        if (current(token)) runtime.notifyPendingChanged()
    }

    fun resume(token: NavigationToken, operationId: OperationId) = launch(token) {
        adoptRecovery(token, observe(token) { gateway.resume(operationId) })
        if (current(token)) runtime.notifyPendingChanged()
    }

    fun acknowledgeRecorded(token: NavigationToken, operationId: OperationId) = launch(token) {
        when (val result = observe(token) { gateway.acknowledgeRecorded(operationId) }) {
            is LocalAcknowledgementResult.Acknowledged -> {
                if (!current(token)) return@launch
                mutableState.update {
                    it.copy(lastMessage = posLocalText(Res.string.pos_setup_the_reviewed_client_result_was_archi_en, Res.string.pos_setup_the_reviewed_client_result_was_archi_ar))
                }
                loadPendingLocked(token)
                if (current(token)) runtime.notifyPendingChanged()
            }
            is LocalAcknowledgementResult.Unresolved -> mutableState.update { it.copy(lastProblem = result.problem) }
        }
    }

    fun catalogPreview(): LocalSetupManifestPreview = gateway.catalogManifestPreview(state.value.catalogRows)

    fun openingPreview(): LocalSetupOpeningManifestPreview =
        gateway.openingManifestPreview(state.value.openingStockRows, state.value.openingFloatRows)

    private suspend fun adoptRecovery(token: NavigationToken, result: LocalSetupMutationResult) {
        if (!current(token)) return
        when (result) {
            is LocalSetupMutationResult.Recorded -> {
                mutableState.update { current ->
                    var next = current.copy(lastRecorded = result, lastProblem = null)
                    next = when (result.kind) {
                        LocalSetupOperationKind.ACKNOWLEDGE -> next.copy(acknowledgeOperation = null)
                        LocalSetupOperationKind.GO_LIVE -> next.copy(goLiveOperation = null)
                        LocalSetupOperationKind.CONFIGURATION -> next.copy(configurationOperation = null)
                        LocalSetupOperationKind.CATALOG_IMPORT_ROW -> next.copy(catalogRowOperation = null)
                        LocalSetupOperationKind.CATALOG_IMPORT_COMPLETE -> next.copy(catalogCompleteOperation = null)
                        LocalSetupOperationKind.OPENING_STOCK_ROW -> next.copy(openingStockOperation = null)
                        LocalSetupOperationKind.OPENING_FLOAT_ROW -> next.copy(openingFloatOperation = null)
                        LocalSetupOperationKind.OPENING_COMPLETE -> next.copy(openingCompleteOperation = null)
                        LocalSetupOperationKind.UNKNOWN -> next
                    }
                    if (result.committed) {
                        // Row identities come from the retained actor journal request, including after
                        // lookup/resume. A terminal rejection never adds rows or clears input manifests.
                        next = when (result.kind) {
                            LocalSetupOperationKind.CATALOG_IMPORT_ROW -> result.catalogRow?.let { row ->
                                if (next.catalogRows.any { it.sourceId == row.sourceId && it != row } ||
                                    (next.catalogRows.none { it.sourceId == row.sourceId } &&
                                        next.catalogRows.size >= LOCAL_SETUP_MAX_MANIFEST_ROWS)) null
                                else next.copy(catalogRows = next.catalogRows.filterNot { it.sourceId == row.sourceId } + row)
                            } ?: next.copy(lastProblem = LocalServiceProblem.STORAGE_UNCERTAIN)
                            LocalSetupOperationKind.OPENING_STOCK_ROW -> result.stockRow?.let { row ->
                                if (next.openingStockRows.any { it.sourceId == row.sourceId && it != row } ||
                                    (next.openingStockRows.none { it.sourceId == row.sourceId } &&
                                        next.openingStockRows.size >= LOCAL_SETUP_MAX_MANIFEST_ROWS)) null
                                else next.copy(openingStockRows = next.openingStockRows.filterNot { it.sourceId == row.sourceId } + row)
                            } ?: next.copy(lastProblem = LocalServiceProblem.STORAGE_UNCERTAIN)
                            LocalSetupOperationKind.OPENING_FLOAT_ROW -> result.floatRow?.let { row ->
                                if (next.openingFloatRows.any { it.sourceId == row.sourceId && it != row } ||
                                    (next.openingFloatRows.none { it.sourceId == row.sourceId } &&
                                        next.openingFloatRows.size >= LOCAL_SETUP_MAX_MANIFEST_ROWS)) null
                                else next.copy(openingFloatRows = next.openingFloatRows.filterNot { it.sourceId == row.sourceId } + row)
                            } ?: next.copy(lastProblem = LocalServiceProblem.STORAGE_UNCERTAIN)
                            // A recovered older completion can coexist with later editor input.
                            // Clear only a draft with the exact submitted count/digest. If it has
                            // changed, preserve it in full; a digest cannot identify an added subset.
                            LocalSetupOperationKind.CATALOG_IMPORT_COMPLETE -> next.copy(
                                catalogRows = if (result.catalogCompletion != null &&
                                    gateway.catalogManifestPreview(next.catalogRows) == result.catalogCompletion)
                                    emptyList() else next.catalogRows)
                            LocalSetupOperationKind.OPENING_COMPLETE -> {
                                val opening = gateway.openingManifestPreview(next.openingStockRows, next.openingFloatRows)
                                val openingCompletion = result.openingCompletion
                                next.copy(
                                    openingStockRows = if (openingCompletion != null &&
                                        opening.stock == openingCompletion.stock) emptyList() else next.openingStockRows,
                                    openingFloatRows = if (openingCompletion != null &&
                                        opening.float == openingCompletion.float) emptyList() else next.openingFloatRows)
                            }
                            else -> next
                        }
                    }
                    next
                }
                loadPendingLocked(token)
                loadResultLocked(token)
                if (result.committed && state.value.checkpointsLoaded) {
                    // Refresh facts without overwriting unsubmitted draft references. Explicit
                    // reload remains the operator's way to replace drafts with all retained rows.
                    loadCheckpointsLocked(token, restoreRows = false)
                }
            }
            is LocalSetupMutationResult.Pending -> mutableState.update { it.copy(lastMessage = sameOriginalMessage()) }
            is LocalSetupMutationResult.NotStaged -> mutableState.update { it.copy(lastProblem = result.problem) }
            is LocalSetupMutationResult.Unresolved -> mutableState.update { it.copy(lastProblem = result.problem) }
        }
    }

    private suspend fun loadResultLocked(token: NavigationToken) {
        val result = observe(token) { gateway.readResult() }
        if (!current(token)) return
        mutableState.update { current ->
            when (result) {
                is LocalSetupReadResult.Available -> current.copy(result = result.value, resultProblem = null)
                is LocalSetupReadResult.Unavailable -> current.copy(result = null, resultProblem = result.problem)
            }
        }
    }

    private suspend fun loadCheckpointsLocked(token: NavigationToken, restoreRows: Boolean = true) {
        val result = observe(token) { gateway.readCheckpoints() }
        if (!current(token)) return
        mutableState.update { current ->
            when (result) {
                is LocalSetupReadResult.Available -> current.copy(
                    checkpointsLoaded = true,
                    checkpoints = result.value,
                    checkpointProblem = null,
                    catalogRows = if (restoreRows && result.value.retainedRowsLoaded) result.value.retainedCatalogRows else current.catalogRows,
                    openingStockRows = if (restoreRows && result.value.retainedRowsLoaded) result.value.retainedStockRows else current.openingStockRows,
                    openingFloatRows = if (restoreRows && result.value.retainedRowsLoaded) result.value.retainedFloatRows else current.openingFloatRows,
                )
                is LocalSetupReadResult.Unavailable -> current.copy(
                    checkpointsLoaded = true,
                    checkpoints = null,
                    checkpointProblem = result.problem,
                )
            }
        }
    }

    private suspend fun loadPendingLocked(token: NavigationToken) {
        val result = observe(token) { gateway.pending() }
        if (!current(token)) return
        mutableState.update { current ->
            when (result) {
                is LocalSetupReadResult.Available -> current.copy(pending = result.value, pendingProblem = null)
                is LocalSetupReadResult.Unavailable -> current.copy(pending = emptyList(), pendingProblem = result.problem)
            }
        }
    }

    private fun launch(token: NavigationToken, block: suspend () -> Unit) {
        if (state.value.busy || !current(token)) return
        val generation = activation
        mutableState.update { it.copy(busy = true, lastProblem = null, lastMessage = null) }
        val job = scope.launch(start = CoroutineStart.LAZY) {
            var failure: LocalServiceProblem? = null
            try {
                if (!current(token)) return@launch
                block()
                currentCoroutineContext().ensureActive()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                com.ukkera.pos.diagnostics.PosDiag.warn("setup.closure", "operation_failed", error = error)
                failure = LocalServiceProblem.UNAVAILABLE
            } finally {
                // A cancelled provider may return after a successor activation starts.
                // It cannot clear that successor's busy flag or publish an old failure.
                if (activated && generation == activation) {
                    work = null
                    if (runtime.ownsLocalAttachment(session, owner, attachmentKey)) {
                        mutableState.update { current ->
                            current.copy(
                                busy = false,
                                lastProblem = current.lastProblem ?: failure?.takeIf { current(token) },
                            )
                        }
                    }
                }
            }
        }
        work = job
        job.start()
    }

    private fun owns(token: NavigationToken): Boolean =
        token.rootGeneration == owner.rootGeneration && token.entryId == owner.entryId && token.area == owner.area &&
            runtime.navigator.isCurrent(token) && runtime.ownsLocalAttachment(session, owner, attachmentKey)

    private fun current(token: NavigationToken): Boolean = !closed && activated && owns(token)

    /** Cancellation is checked even if a provider swallowed it or returned from NonCancellable.
     * This fences presentation only; the gateway/master still own the original durable outcome. */
    private suspend fun <T> observe(token: NavigationToken, block: suspend () -> T): T {
        currentCoroutineContext().ensureActive()
        if (!current(token)) throw CancellationException("Setup presentation retired")
        val value = block()
        currentCoroutineContext().ensureActive()
        if (!current(token)) throw CancellationException("Setup presentation retired")
        val problem = when (value) {
            is LocalSetupReadResult.Unavailable -> value.problem
            is LocalSetupMutationResult.NotStaged -> value.problem
            is LocalSetupMutationResult.Unresolved -> value.problem
            is LocalAcknowledgementResult.Unresolved -> value.problem
            else -> null
        }
        if (problem == LocalServiceProblem.SESSION_ENDED) {
            val cleanup = LocalSessionCleanup()
            cleanup.attempt { deactivate() }
            cleanup.attempt { runtime.localSessionEnded(session, problem) }
            cleanup.throwIfFailed()
            // The root is retired before any caller can republish the private projection.
            throw CancellationException("Setup session ended")
        }
        return value
    }

    private fun sameOriginalMessage(): LocalText = posLocalText(Res.string.pos_setup_no_terminal_result_was_observed_keep_en, Res.string.pos_setup_no_terminal_result_was_observed_keep_ar)
}
