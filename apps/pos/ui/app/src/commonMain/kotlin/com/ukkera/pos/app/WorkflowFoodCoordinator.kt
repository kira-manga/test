package com.ukkera.pos.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal data class FoodFloorUiState(
    val sessionScopeKey: String? = null,
    val knownFloors: List<LocalFoodUiFloor> = emptyList(),
    val cachedTables: LocalFoodUiBody.Tables? = null,
    val modalTableId: DomainId? = null,
)

internal enum class FoodQuickAutoPhase { REQUESTED, CONFIRMED, STAGED, SUBMITTED, ACKNOWLEDGED }

internal data class FoodQuickAutoRequest(
    val workflow: LocalWorkflow,
    val action: LocalAction,
    val phase: FoodQuickAutoPhase = FoodQuickAutoPhase.REQUESTED,
)

internal enum class FoodKdsStatusFilter { ALL, QUEUED, PREPARING, READY }

/**
 * Entry-scoped (never process-global) UI state holder for Food/Floor/KDS views.
 * Lives on the active controller's attachment lifetime and automatically clears all cached
 * floor/table/modal and quick-auto-advance state on logout, branch switch, or session change.
 */
internal class FoodUiSessionStateHolder {
    private val mutableFloorState = MutableStateFlow(FoodFloorUiState())
    val floorState: StateFlow<FoodFloorUiState> = mutableFloorState.asStateFlow()
    var floorSnapshot by mutableStateOf(FoodFloorUiState())
        private set

    private val mutableQuickAuto = MutableStateFlow<FoodQuickAutoRequest?>(null)
    val quickAuto: StateFlow<FoodQuickAutoRequest?> = mutableQuickAuto.asStateFlow()

    var gridWidthDp by mutableFloatStateOf(960f)
    var checksSearchQuery by mutableStateOf("")
    var checksSelectedChannel by mutableStateOf<String?>(null)
    var menuSearchQuery by mutableStateOf("")
    var customizingRecipeId by mutableStateOf<DomainId?>(null)
    var kdsStatusFilter by mutableStateOf(FoodKdsStatusFilter.ALL)

    private fun updateFloor(next: FoodFloorUiState) {
        mutableFloorState.value = next
        floorSnapshot = next
    }

    fun ensureSessionScope(scopeKey: String?) {
        if (scopeKey == null) return
        val current = mutableFloorState.value
        if (current.sessionScopeKey != null && current.sessionScopeKey != scopeKey) {
            clearAll()
        }
        if (mutableFloorState.value.sessionScopeKey != scopeKey) {
            updateFloor(mutableFloorState.value.copy(sessionScopeKey = scopeKey))
        }
    }

    fun syncFloors(scopeKey: String?, floors: List<LocalFoodUiFloor>) {
        ensureSessionScope(scopeKey)
        val current = mutableFloorState.value
        if (current.knownFloors != floors || current.modalTableId != null) {
            updateFloor(current.copy(sessionScopeKey = scopeKey ?: current.sessionScopeKey, knownFloors = floors, modalTableId = null))
        }
    }

    fun syncTables(scopeKey: String?, tables: LocalFoodUiBody.Tables) {
        ensureSessionScope(scopeKey)
        val current = mutableFloorState.value
        if (current.cachedTables != tables || current.modalTableId != null) {
            updateFloor(current.copy(sessionScopeKey = scopeKey ?: current.sessionScopeKey, cachedTables = tables, modalTableId = null))
        }
    }

    fun openTableModal(scopeKey: String?, tables: LocalFoodUiBody.Tables, tableId: DomainId) {
        ensureSessionScope(scopeKey)
        val current = mutableFloorState.value
        updateFloor(
            current.copy(
                sessionScopeKey = scopeKey ?: current.sessionScopeKey,
                cachedTables = tables,
                modalTableId = tableId,
            ),
        )
    }

    fun clearTableModal() {
        val current = mutableFloorState.value
        if (current.modalTableId != null) {
            updateFloor(current.copy(modalTableId = null))
        }
    }

    fun startQuickAuto(workflow: LocalWorkflow, action: LocalAction) {
        mutableQuickAuto.value = FoodQuickAutoRequest(workflow, action, FoodQuickAutoPhase.REQUESTED)
    }

    fun advanceQuickAuto(expected: FoodQuickAutoRequest, nextPhase: FoodQuickAutoPhase) {
        if (mutableQuickAuto.value == expected) {
            mutableQuickAuto.value = expected.copy(phase = nextPhase)
        }
    }

    fun clearQuickAuto() {
        mutableQuickAuto.value = null
    }

    fun clearAll() {
        updateFloor(FoodFloorUiState())
        mutableQuickAuto.value = null
        checksSearchQuery = ""
        checksSelectedChannel = null
        menuSearchQuery = ""
        customizingRecipeId = null
        kdsStatusFilter = FoodKdsStatusFilter.ALL
    }
}

/**
 * Cohesive internal coordinator owned by [LocalWorkflowController] for food/kitchen
 * selection, menu & recipient form restoration, kitchen task handoff, food price preview,
 * and post-acknowledgement food follow-up navigation.
 */
internal class WorkflowFoodCoordinator(
    private val context: WorkflowCoordinatorContext,
    private val reviewAttachment: (NavigationToken) -> Unit,
    private val restoreInputUnavailable: (LocalServiceProblem) -> Boolean,
    private val beginForm: (LocalActionForm) -> Unit,
    private val applyDraft: (LocalFormDraft) -> Unit,
    private val clearFrozen: () -> Unit,
    private val parseFields: (List<LocalFormField.Scalar>, Map<LocalField, LocalDraftValue>, DomainId?) -> List<LocalScalarInput>?,
    private val onPageAccepted: (LocalWorkflowQuery) -> Unit,
    private val currentOriginalAction: () -> LocalAction?,
    private val matchesOperation: (OperationId, LocalOperationResult, LocalAction?) -> Boolean,
) {
    private var previewEpoch = 0L

    fun onSessionInactive() {
        previewEpoch++
    }

    /** Bounded original-source reads only; they never stage, dispatch, acknowledge or create identities. */
    suspend fun restoreFoodInputForm(
        input: LocalFormInputContinuation,
        query: LocalWorkflowQuery,
        page: LocalWorkflowPage,
        source: LocalActionForm,
        ticket: WorkflowRequestTicket,
    ): LocalActionForm? {
        return when (input.action) {
            in foodSelectionActions -> {
                val selected = query.food as? LocalFoodUiQuery.Menu ?: return null
                val currentMenu = page.food?.body as? LocalFoodUiBody.Menu ?: return null
                val originals = input.foodMenuSourceQueries(selected) ?: return null
                if (input.action == LocalAction.FOOD_ADD) {
                    // The menu response echoes an add selector; it is not a fresh owner cut.
                    val orderId = selected.orderId ?: return null
                    val target = readFoodInputSource(LocalFoodUiQuery.Check(orderId), ticket) ?: return null
                    val check = (target.food?.body as? LocalFoodUiBody.Check)?.check ?: return null
                    if (check.orderId != orderId || check.orderStorageRevision != selected.expectedOrderStorageRevision) return null
                }
                // At most eight unique original queries, not a next-page loop or catalog crawl.
                // Keep the displayed page as its one real cut; only exact row inputs are joined.
                val menus = mutableMapOf<LocalFoodUiQuery.Menu, LocalFoodUiBody.Menu>()
                for (original in originals) {
                    val fresh = if (original == selected) page else readFoodInputSource(original, ticket) ?: return null
                    if (!context.isTicketCurrent(ticket)) return null
                    val menu = fresh.food?.body as? LocalFoodUiBody.Menu ?: return null
                    if (fresh.forms.singleOrNull { it.action == input.action && it.version == input.version } != source) return null
                    menus[original] = menu
                }
                input.freshFoodSelectionForm(source, selected, currentMenu.catalogRevision, menus)
            }
            LocalAction.FOOD_OFFER_HANDOFF -> {
                restoreFoodRecipientForm(input, query, page, source, ticket)
            }
            else -> source
        }
    }

    /** One fresh root-to-terminal discovery, never a merged public page or an old cursor.
     * Keep the actual selected page only until the whole chain is accepted. A changed business cut,
     * denied page, repeated actor/cursor or unfinished bounded traversal leaves input inactive. */
    private suspend fun restoreFoodRecipientForm(
        input: LocalFormInputContinuation,
        query: LocalWorkflowQuery,
        page: LocalWorkflowPage,
        source: LocalActionForm,
        ticket: WorkflowRequestTicket,
    ): LocalActionForm? {
        val root = query.food as? LocalFoodUiQuery.Recipients ?: return null
        val original = input.foodRecipientSource ?: return null
        if (root.after != null || root != original.copy(after = null)) return null
        val selected = input.values[LocalField.RECIPIENT_ID]
            ?.takeIf { it.inputIdentityOrigin == LocalInputIdentityOrigin.SELECTED }?.text ?: return null
        val revision = page.food?.branchRevision ?: return null
        val queries = mutableSetOf<LocalFoodUiQuery.Recipients>()
        val recipients = mutableSetOf<DomainId>()
        var currentQuery = root
        var currentPage = page
        var selectedPage: LocalFoodUiPage? = null
        repeat(128) {
            if (!context.isTicketCurrent(ticket) || !queries.add(currentQuery)) return null
            val fresh = currentPage.food ?: return null
            val body = fresh.body as? LocalFoodUiBody.Recipients ?: return null
            if (fresh.query != currentQuery || fresh.branchRevision != revision ||
                body.orderId != root.orderId || body.orderStorageRevision != root.expectedOrderStorageRevision ||
                currentPage.forms.singleOrNull { it.action == input.action && it.version == input.version } != source ||
                body.recipients.any { it.actorId == context.session.display.actorId || !recipients.add(it.actorId) }) return null
            if (body.recipients.any { it.actorId.value == selected }) selectedPage = fresh
            val next = fresh.next
            if (next == null) {
                val matched = selectedPage ?: return null
                return input.freshFoodRecipientForm(source, matched.query as LocalFoodUiQuery.Recipients,
                    matched.body as LocalFoodUiBody.Recipients, context.session.display.actorId)
            }
            val continuation = next as? LocalFoodUiQuery.Recipients ?: return null
            if (continuation.orderId != root.orderId || continuation.expectedOrderStorageRevision != root.expectedOrderStorageRevision ||
                continuation.after == null || continuation in queries) return null
            if (queries.size == 128) {
                restoreInputUnavailable(LocalServiceProblem.FOOD_CAPACITY_REQUIRED)
                return null
            }
            currentQuery = continuation
            currentPage = readFoodInputSource(continuation, ticket) ?: return null
        }
        return null // No truncated discovery can enable confirmation.
    }

    /** Reply identity is checked after every suspension on the same attachment and navigation ticket. */
    private suspend fun readFoodInputSource(selected: LocalFoodUiQuery, ticket: WorkflowRequestTicket): LocalWorkflowPage? {
        if (!context.isTicketCurrent(ticket)) return null
        val query = LocalWorkflowQuery(LocalWorkflow.FOOD, food = selected)
        val result = context.gateway.read(query)
        currentCoroutineContext().ensureActive()
        if (!context.isTicketCurrent(ticket)) return null
        val page = (result as? LocalReadResult.Available)?.page
        if (page == null || !matchesFoodPage(query, page)) {
            restoreInputUnavailable((result as? LocalReadResult.Unavailable)?.problem ?: LocalServiceProblem.UNAVAILABLE)
            return null
        }
        return snapshotPage(page)
    }

    /** Read selectors share this controller's actor, cancellation and leave-guard lifetime. */
    fun selectFood(query: LocalFoodUiQuery, token: NavigationToken) {
        val state = context.state
        if (context.foodCashFinancialOnly && !query.isFoodCashFinancialUiQuery()) return
        if (context.foodChecksOnly && !query.isFoodCheckUiQuery()) return
        if (context.foodTableAssignmentsOnly && !query.isFoodTableAssignmentUiQuery()) return
        if (context.foodTableAssignmentsOnly && !matchesTableAssignmentSelection(query)) return
        if (context.foodChecksOnly && query is LocalFoodUiQuery.Menu && query.orderId != null) {
            val selected = state.foodQuery as? LocalFoodUiQuery.Menu
            val check = state.page?.food?.takeIf { it.query == state.foodQuery }?.body as? LocalFoodUiBody.Check
            val sameMenuTarget = selected?.let { it.orderId == query.orderId &&
                it.expectedOrderStorageRevision == query.expectedOrderStorageRevision } == true
            val currentCheckTarget = check?.foodCheckAddMenu()?.let { it.orderId == query.orderId &&
                it.expectedOrderStorageRevision == query.expectedOrderStorageRevision } == true
            if (!sameMenuTarget && !currentCheckTarget) return
        }
        // A renewed station-only account may lose catalog discovery but retain a station
        // grant. An explicit selector can request a fresh protected attachment review; it
        // cannot adopt old page metadata, replace preserved input or authorize an action.
        val reviewingKitchen = state.workflow == LocalWorkflow.KITCHEN &&
            state.attachmentReviewRequired && state.formInput == null
        // A floor-only employee may no longer read MyChecks after renewal. Explicitly
        // opening the directory can obtain a new protected cut, never an order grant.
        val reviewingFloorDirectory = state.workflow == LocalWorkflow.FOOD && query is LocalFoodUiQuery.FloorDirectory &&
            query.assignment == null && state.attachmentReviewRequired && state.formInput == null
        val reviewingFinancial = context.foodCashFinancialOnly && state.attachmentReviewRequired && state.formInput == null
        val reviewingSelector = reviewingKitchen || reviewingFloorDirectory || reviewingFinancial
        val accepted = if (reviewingSelector) context.acceptsEntry(token) && !context.blocksParentWork() else context.accepts(token)
        if (!query.canAppearIn(state.workflow) || !accepted || state.working ||
            state.form != null || state.formFrozen) return
        val boardOrigin = if (state.workflow == LocalWorkflow.KITCHEN) {
            val origin = state.kitchenBoardOrigin ?: (state.foodQuery as? LocalFoodUiQuery.StationTasks)
            origin?.takeIf { when (query) {
                is LocalFoodUiQuery.Task -> query.stationId == it.stationId
                is LocalFoodUiQuery.StationTasks -> state.kitchenBoardOrigin != null && query == it
                else -> false
            } }
        } else null
        context.deactivatePhysical()
        // Retire the accepted private page in the same emission as its selector. A collector
        // must not observe an old page under the new selection before load() clears it.
        context.mutableState.update { it.copy(foodQuery = query, kitchenBoardOrigin = boardOrigin, page = null, readProblem = null,
            reconnectingFromOffline = it.reconnectingFromOffline || it.readProblem in connectivityReadProblems,
            foodUnavailable = null, search = "", reference = null) }
        context.activateRetailPhysical(context.state.workflow, null, query)
        context.activateSupplierPhysical()
        // Attachment review still checks pending work and the current authorized source.
        // Ordinary selection retains the common operation/result panel without mutation.
        if (reviewingSelector) reviewAttachment(context.runtime.navigator.token()) else context.load(null, false)
    }

    /** Refusal-only source matching; selecting or rereading never creates an assignment. */
    private fun matchesTableAssignmentSelection(query: LocalFoodUiQuery): Boolean {
        val state = context.state
        val selected = state.foodQuery
        val source = state.page?.food?.takeIf { it.query == selected }
        val assignment = (source?.body as? LocalFoodUiBody.TableAssignment)?.target ?: selected.tableAssignmentTarget()
        if (query is LocalFoodUiQuery.TableAssignment) {
            val check = (source?.body as? LocalFoodUiBody.Check)?.check
            return check?.let { it.orderId == query.orderId && it.orderStorageRevision == query.expectedOrderStorageRevision } == true ||
                assignment?.let { it.orderId == query.orderId && it.expectedOrderStorageRevision == query.expectedOrderStorageRevision } == true ||
                query == selected
        }
        val target = query.tableAssignmentTarget() ?: return true
        return target == assignment
    }

    /** Menu paging retains the exact selected Add target; browsing never supplies an owner grant. */
    fun openFoodMenu(token: NavigationToken) {
        if (context.foodTableAssignmentsOnly || context.foodCashFinancialOnly) return
        val state = context.state
        val query = if (context.foodChecksOnly) {
            val selected = state.foodQuery as? LocalFoodUiQuery.Menu
            selected?.copy(after = null) ?: (state.page?.food?.takeIf { it.query == state.foodQuery }
                ?.body as? LocalFoodUiBody.Check)?.foodCheckAddMenu() ?: LocalFoodUiQuery.Menu()
        } else LocalFoodUiQuery.Menu()
        selectFood(query, token)
    }

    /** The displayed row chooses a fresh read, not a command or a new expected revision. */
    fun chooseKitchenTask(selected: LocalFoodUiTask, action: LocalAction, token: NavigationToken): Boolean {
        val state = context.state
        if (state.workflow != LocalWorkflow.KITCHEN || !context.accepts(token) || !state.canStart) return false
        val board = state.foodQuery as? LocalFoodUiQuery.StationTasks ?: return false
        val source = state.page?.food ?: return false
        val rows = source.body as? LocalFoodUiBody.Tasks ?: return false
        if (source.query != board || selected.stationId != board.stationId || action != selected.kitchenBoardAction() ||
            rows.tasks.singleOrNull { it.matchesKitchenBoardSelection(selected) } == null) return false
        val target = LocalFoodUiQuery.Task(selected.stationId, selected.taskId)
        val query = LocalWorkflowQuery(LocalWorkflow.KITCHEN, food = target)
        context.mutableState.update { it.copy(foodQuery = target, kitchenBoardOrigin = board, page = null,
            readProblem = null,
            reconnectingFromOffline = it.reconnectingFromOffline || it.readProblem in connectivityReadProblems,
            foodUnavailable = null, search = "", reference = null) }
        context.runWork(LocalWorkBusy.READING, null) { ticket ->
            val result = context.gateway.read(query)
            currentCoroutineContext().ensureActive()
            if (!context.isTicketCurrent(ticket) || context.state.foodQuery != target) return@runWork
            val page = (result as? LocalReadResult.Available)?.page
            val tasks = page?.food?.body as? LocalFoodUiBody.Tasks
            val task = tasks?.tasks?.singleOrNull()
            val form = page?.forms?.singleOrNull { it.action == action }
            if (page == null || !matchesFoodPage(query, page) || task == null ||
                !task.matchesKitchenBoardSelection(selected) || form?.matchesKitchenBoardTask(task, action) != true) {
                foodReadFailure((result as? LocalReadResult.Unavailable)?.problem ?: LocalServiceProblem.FOOD_TARGET_UNAVAILABLE,
                    preserveMenuDraft = false)
                return@runWork
            }
            applyFoodPage(query, page)
            beginForm(form)
        }
        return true
    }

    /** Normal selection still performs a fresh protected read and preserves unresolved originals. */
    fun returnKitchenBoard(token: NavigationToken) {
        val state = context.state
        if (state.workflow != LocalWorkflow.KITCHEN) return
        val board = state.kitchenBoardOrigin ?: (state.foodQuery as? LocalFoodUiQuery.Task)
            ?.let { LocalFoodUiQuery.StationTasks(it.stationId) } ?: return
        selectFood(board, token)
    }

    fun chooseFood(
        recipeId: DomainId,
        choiceId: DomainId,
        token: NavigationToken,
        servingCount: Int = 1,
        itemNote: String = "",
        seatNote: String = "",
        course: Int? = null,
        held: Boolean = false,
    ) {
        val state = context.state
        if (state.workflow != LocalWorkflow.FOOD || !context.accepts(token) || state.working ||
            state.recoveryRequired || state.formFrozen) return
        if (servingCount !in 1..8 || (course != null && course !in 1..8)) return
        val page = state.page?.food ?: return
        if (page.query != state.foodQuery) return
        val menuQuery = page.query as? LocalFoodUiQuery.Menu ?: return
        val menu = page.body as? LocalFoodUiBody.Menu ?: return
        val recipe = menu.recipes.singleOrNull { it.recipeId == recipeId && it.active } ?: return
        val choice = recipe.choices.singleOrNull { it.choiceId == choiceId } ?: return
        val source = state.page.forms.singleOrNull { it.action in foodSelectionActions } ?: return
        if (context.foodChecksOnly && !source.isFoodCheckUiForm(menuQuery)) return
        val existing = state.form
        val draft = if (existing == null) newFoodSelectionDraft(source, recipe, choice, menuQuery, servingCount, itemNote, seatNote, course, held) else {
            if (existing.descriptor.action != source.action || existing.lines.size >= 8 ||
                existing.foodServingCount()?.let { it + servingCount <= 8 } != true ||
                !existing.matchesFoodMenu(menuQuery, menu.catalogRevision)) return
            appendFoodSelectionDraft(existing, recipe, choice, menuQuery, servingCount, itemNote, seatNote, course, held)
        }
        if (!draft.matchesFoodMenu(menuQuery, menu.catalogRevision)) return
        if (existing == null) {
            clearFrozen()
            context.mutableState.update { it.copy(operationId = null, operation = null, stageUncertain = false) }
        }
        applyDraft(draft)
    }

    /** Opens the existing FOOD_SEND review form pre-selected to all NOT_SENT portions of [course]. */
    fun openFoodFireCourseForm(course: Int?, token: NavigationToken): Boolean {
        val state = context.state
        if (state.workflow != LocalWorkflow.FOOD || !context.accepts(token) || !state.canStart) return false
        val page = state.page ?: return false
        val checkBody = page.food?.body as? LocalFoodUiBody.Check ?: return false
        val sendForm = page.forms.singleOrNull { it.action == LocalAction.FOOD_SEND } ?: return false
        val targetPortionIds = checkBody.portions
            .filter { it.preparation == LocalFoodPreparation.NOT_SENT && it.course == course }
            .take(8)
            .map { it.portionId }
            .toSet()
        if (targetPortionIds.isEmpty()) return false
        val portionField = sendForm.fields.filterIsInstance<LocalFormField.Scalar>()
            .singleOrNull { it.field == LocalField.PORTION_ID } ?: return false
        val matchingRefs = portionField.references.filter { it.reference.id in targetPortionIds }.map { it.reference }
        if (matchingRefs.isEmpty()) return false
        val prefilled = sendForm.copy(fields = sendForm.fields.map { field ->
            if (field is LocalFormField.Scalar && field.field == LocalField.PORTION_ID)
                field.copy(initialValue = LocalScalarValue.References(matchingRefs))
            else field
        })
        beginForm(prefilled)
        return true
    }

    /** Opens the multi-serving commercial line split form pre-targeted to [sourceLineId]. */
    fun openFoodSplitLineForm(sourceLineId: DomainId, token: NavigationToken) {
        val state = context.state
        if (state.workflow != LocalWorkflow.FOOD || !context.accepts(token) || !state.canStart) return
        val page = state.page ?: return
        val checkBody = page.food?.body as? LocalFoodUiBody.Check ?: return
        val splitForm = page.forms.singleOrNull { it.action == LocalAction.FOOD_SPLIT_COMMERCIAL_LINE } ?: return
        val lineMembers = checkBody.portions.filter {
            it.commercialLineId == sourceLineId && it.preparation == LocalFoodPreparation.NOT_SENT
        }
        if (lineMembers.size < 2) return
        val lineMemberIds = lineMembers.map { it.portionId }.toSet()
        val defaultSplitIds = setOf(lineMembers.last().portionId)
        val prefilled = splitForm.copy(fields = splitForm.fields.map { field ->
            when {
                field is LocalFormField.Scalar && field.field == LocalField.FOOD_SOURCE_LINE_ID ->
                    field.copy(initialValue = LocalScalarValue.Choice(sourceLineId.value))
                field is LocalFormField.Scalar && field.field == LocalField.PORTION_ID -> {
                    val scoped = field.references.filter { it.reference.id in lineMemberIds }
                    val defaultRefs = scoped.filter { it.reference.id in defaultSplitIds }.map { it.reference }
                    field.copy(
                        references = scoped,
                        initialValue = defaultRefs.takeIf { it.isNotEmpty() }?.let(LocalScalarValue::References),
                    )
                }
                else -> field
            }
        })
        beginForm(prefilled)
    }

    /** An explicit current-page selection, not a manually entered employee ID or copied grant. */
    fun chooseFoodRecipient(recipientId: DomainId, token: NavigationToken) {
        val state = context.state
        if (state.workflow != LocalWorkflow.FOOD || !context.accepts(token) || !state.canStart) return
        val page = state.page?.food ?: return
        val query = page.query as? LocalFoodUiQuery.Recipients ?: return
        val body = page.body as? LocalFoodUiBody.Recipients ?: return
        if (query != state.foodQuery || body.orderId != query.orderId || body.orderStorageRevision != query.expectedOrderStorageRevision) return
        val recipient = body.recipients.singleOrNull { it.actorId == recipientId && it.actorId != page.actorId } ?: return
        val source = state.page.forms.singleOrNull { it.action == LocalAction.FOOD_OFFER_HANDOFF } ?: return
        val descriptor = foodRecipientForm(source, recipient) ?: return
        // Only this explicit selection allocates the offer identity; staging freezes the same
        // bytes and original operation ID through timeout, retry, expiry and durable recovery.
        val created = foodActionDraft(descriptor)
        val selected = created.values[LocalField.RECIPIENT_ID]?.copy(inputIdentityOrigin = LocalInputIdentityOrigin.SELECTED) ?: return
        val draft = created.copy(values = created.values + (LocalField.RECIPIENT_ID to selected), dirty = true,
            foodRecipientSource = query)
        if (!draft.withinInputBound()) {
            context.mutableState.update { it.copy(issue = LocalInputIssue(tooLarge = true)) }
            return
        }
        clearFrozen()
        context.mutableState.update { it.copy(operationId = null, operation = null, stageUncertain = false) }
        applyDraft(draft)
    }

    fun refreshFood(token: NavigationToken, nextPage: Boolean) {
        val state = context.state
        if (!context.accepts(token) || state.working || state.formFrozen) return
        val query = if (nextPage) state.page?.food?.next ?: return else when (val selected = state.foodQuery) {
            is LocalFoodUiQuery.FloorDirectory -> selected.copy(after = null)
            is LocalFoodUiQuery.FloorTables -> selected.copy(after = null)
            is LocalFoodUiQuery.MyChecks -> selected.copy(after = null)
            is LocalFoodUiQuery.OwnClaims -> selected.copy(after = null)
            is LocalFoodUiQuery.OwnPendingPayments -> selected.copy(after = null)
            is LocalFoodUiQuery.Check -> selected.copy(afterPortionId = null)
            is LocalFoodUiQuery.Menu -> selected.copy(after = null)
            is LocalFoodUiQuery.ConfiguredStations -> selected.copy(after = null)
            is LocalFoodUiQuery.StationTasks -> selected.copy(afterTaskId = null)
            is LocalFoodUiQuery.Recipients -> selected.copy(after = null)
            is LocalFoodUiQuery.Incoming -> selected.copy(cursor = null)
            is LocalFoodUiQuery.IncomingKnownOrder -> selected.copy(expectedOrderStorageRevision = null)
            else -> selected
        }
        if (!query.canAppearIn(state.workflow)) return
        val form = state.form
        if (form == null) {
            context.mutableState.update { it.copy(foodQuery = query, page = null, foodPricePreview = null, foodPricePreviewProblem = null, readProblem = null,
                reconnectingFromOffline = it.reconnectingFromOffline || it.readProblem in connectivityReadProblems,
                foodUnavailable = null) }
            context.load(null, false)
        } else if (form.descriptor.action in foodSelectionActions && query is LocalFoodUiQuery.Menu && !state.recoveryRequired) {
            // Browsing another menu page does not rewrite previously selected servings. Only
            // an exact matching catalog generation can extend the same ephemeral editor.
            val request = LocalWorkflowQuery(LocalWorkflow.FOOD, food = query)
            context.mutableState.update { it.copy(foodQuery = query, page = null, form = form.copy(confirmed = false),
                foodPricePreview = null, foodPricePreviewProblem = null, readProblem = null,
                reconnectingFromOffline = it.reconnectingFromOffline || it.readProblem in connectivityReadProblems,
                foodUnavailable = null) }
            context.runWork(LocalWorkBusy.READING, null) { ticket ->
                val read = try { context.gateway.read(request) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (failure: Exception) { com.ukkera.pos.diagnostics.PosDiag.warn("ui.food", "refreshFood_failed", error = failure); LocalReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
                currentCoroutineContext().ensureActive()
                if (!context.isTicketCurrent(ticket)) return@runWork
                when (read) {
                    is LocalReadResult.Available -> applyFoodPage(request, read.page, preserveMenuDraft = true)
                    is LocalReadResult.Unavailable -> foodReadFailure(read.problem, preserveMenuDraft = true)
                }
            }
        }
    }

    fun matchesFoodPage(query: LocalWorkflowQuery, page: LocalWorkflowPage): Boolean {
        val food = page.food ?: return false
        val display = context.session.display
        return query.workflow.usesFoodQueries && page.workflow == query.workflow && food.query == query.food &&
            food.query.canAppearIn(query.workflow) &&
            food.companyId == display.companyId && food.branchId == display.branchId && food.actorId == display.actorId &&
            page.records.isEmpty() && page.branchReport == null && page.nextCursor == null && page.priceControls == null &&
            (!context.foodCashFinancialOnly || page.matchesFoodCashFinancialUiPage(food.query)) &&
            (!context.foodChecksOnly || page.matchesFoodCheckUiPage(food.query)) &&
            (!context.foodTableAssignmentsOnly || page.matchesFoodTableAssignmentUiPage(food.query))
    }

    fun applyFoodPage(query: LocalWorkflowQuery, page: LocalWorkflowPage, preserveMenuDraft: Boolean = false) {
        if (!matchesFoodPage(query, page) || query.food != context.state.foodQuery) {
            foodReadFailure(LocalServiceProblem.UNAVAILABLE, preserveMenuDraft)
            return
        }
        val food = page.food ?: return
        if (preserveMenuDraft) {
            val form = context.state.form
            val menu = food.body as? LocalFoodUiBody.Menu
            val selection = food.query as? LocalFoodUiQuery.Menu
            if (form == null || menu == null || selection == null || !form.matchesFoodMenu(selection, menu.catalogRevision)) {
                foodReadFailure(LocalServiceProblem.FOOD_TARGET_UNAVAILABLE, preserveMenuDraft = true)
                return
            }
        }
        onPageAccepted(query)
        context.mutableState.update { cur -> cur.copy(page = snapshotPage(page),
            form = cur.form?.let { if (preserveMenuDraft) it.copy(confirmed = false) else it },
            foodPricePreview = null, foodPricePreviewProblem = null, readProblem = null, reconnectingFromOffline = false, foodUnavailable = null, liveUpdatesDeferred = false) }
    }

    private fun foodReadFailure(problem: LocalServiceProblem, preserveMenuDraft: Boolean) {
        context.mutableState.update { cur -> cur.copy(page = null, foodPricePreview = null, foodPricePreviewProblem = null, readProblem = problem, reconnectingFromOffline = false,
            foodUnavailable = foodUnavailableReason(problem), form = cur.form.takeIf { preserveMenuDraft }) }
        context.permissionFailure(problem)
    }

    /** An explicit protected price read. No operation identity, journal or business effect. */
    fun previewDisplayCurrent(token: NavigationToken): Boolean = context.state.workflow == LocalWorkflow.FOOD &&
        context.accepts(token) && context.session.lifecycle?.value == LocalSessionLifecycle.ACTIVE && !context.state.formFrozen &&
        context.state.form?.descriptor?.action in foodSelectionActions

    fun previewFood(token: NavigationToken) {
        val state = context.state
        if (!previewDisplayCurrent(token) || state.working ||
            state.recoveryRequired || state.formFrozen || state.referencePicker != null) return
        val form = state.form ?: return
        val input = foodPreviewInput(form) ?: return
        val epoch = previewEpoch
        context.mutableState.update { it.copy(foodPricePreview = null, foodPricePreviewProblem = null) }
        context.runWork(LocalWorkBusy.FOOD_PREVIEW, null) { ticket ->
            val result = context.gateway.previewFood(input.snapshot())
            currentCoroutineContext().ensureActive()
            if (!context.isTicketCurrent(ticket) || context.state.form !== form || previewEpoch != epoch) return@runWork
            if (context.session.lifecycle?.value != LocalSessionLifecycle.ACTIVE) {
                previewUnavailable(LocalServiceProblem.SESSION_ENDED)
                return@runWork
            }
            when (result) {
                is LocalFoodPricePreviewResult.Available -> {
                    if (!input.sameSelection(result.preview.input)) previewUnavailable(LocalServiceProblem.UNAVAILABLE)
                    else context.mutableState.update { it.copy(foodPricePreview = result.preview.copy(
                        input = result.preview.input.snapshot(), lines = result.preview.lines.toList()),
                        foodPricePreviewProblem = null) }
                }
                is LocalFoodPricePreviewResult.Unavailable -> {
                    previewUnavailable(result.problem)
                    if (result.field != null && context.isTicketCurrent(ticket)) context.mutableState.update { it.copy(issue = LocalInputIssue(result.field)) }
                }
            }
        }
    }

    private fun foodPreviewInput(form: LocalFormDraft): LocalFoodPreviewInput? {
        if (form.descriptor.action !in foodSelectionActions || form.foodServingCount()?.let { it in 1..8 } != true) return null
        val values = parseFields(form.descriptor.fields.filterIsInstance<LocalFormField.Scalar>(), form.values, null) ?: return null
        val group = form.descriptor.fields.filterIsInstance<LocalFormField.Lines>().singleOrNull() ?: return null
        if (form.lines.size !in group.minimumLines..group.maximumLines) return null
        val lines = form.lines.map { line ->
            val parsed = parseFields(group.columns, line.values, line.lineId) ?: return null
            val identities = try { line.foodPortionIdentityInput() }
            catch (_: IllegalArgumentException) { return null }
            LocalInputLine(line.lineId, parsed + listOfNotNull(identities))
        }
        return try { LocalFoodPreviewInput(form.descriptor.action, form.descriptor.version, values, lines) }
        catch (_: IllegalArgumentException) {
            context.mutableState.update { it.copy(issue = LocalInputIssue(tooLarge = true)) }
            null
        }
    }

    fun previewUnavailable(problem: LocalServiceProblem) {
        context.mutableState.update { it.copy(foodPricePreview = null, foodPricePreviewProblem = problem) }
        context.permissionFailure(problem)
    }

    fun recordedFoodFollowUp(recorded: LocalOperationResult.Recorded): LocalFoodUiQuery? {
        val originalAction = currentOriginalAction()
        val state = context.state
        if (context.foodCashFinancialOnly) {
            if (!matchesOperation(recorded.operationId, recorded, originalAction)) return null
            return recorded.foodCashFinancial?.followUp
        }
        // ACK resolves this original only. Its board origin chooses a new protected read,
        // including after a recorded refusal; it never supplies task/result authority.
        if (state.workflow == LocalWorkflow.KITCHEN &&
            originalAction in setOf(LocalAction.FOOD_STATION_START, LocalAction.FOOD_STATION_READY))
            state.kitchenBoardOrigin?.let { return it }
        if (!state.workflow.usesFoodQueries || originalAction?.workflow != LocalWorkflow.FOOD ||
            !originalAction.canAppearIn(state.workflow) ||
            recorded.decision != LocalRecordedDecision.APPLIED) return null
        // Financial results carry the exact document selector, never a storage generation in
        // a domain-revision field. Each post-ACK read authorizes that document independently.
        val reference = recorded.result?.reference
        if (reference != null && reference.revision == null && reference.parentId == null) when (originalAction) {
            LocalAction.FOOD_BEGIN_COLLECTION, LocalAction.FOOD_PAYMENT_APPLY -> return reference.takeIf { it.kind == LocalRecordKind.FOOD_COLLECTION }
                ?.let { LocalFoodUiQuery.Collection(it.id) }
            LocalAction.FOOD_FINALIZE_PAID -> return reference.takeIf { it.kind == LocalRecordKind.FOOD_SALE }
                ?.let { LocalFoodUiQuery.Receipt(it.id) }
            LocalAction.FOOD_CANCEL_WHOLE_UNSENT -> return reference.takeIf { it.kind == LocalRecordKind.FOOD_REFUND }
                ?.let { LocalFoodUiQuery.Refund(it.id) }
            LocalAction.FOOD_RECORD_QUALITY_CLAIM -> return reference.takeIf { it.kind == LocalRecordKind.FOOD_QUALITY_CLAIM }
                ?.let { LocalFoodUiQuery.Claim(it.id) }
            LocalAction.FOOD_SEND_RESERVED, LocalAction.FOOD_PAID_PICKUP -> return reference.takeIf { it.kind == LocalRecordKind.FOOD_ORDER }
                ?.let { LocalFoodUiQuery.Check(it.id) }
            LocalAction.FOOD_CLOSE_RESOLVED -> return LocalFoodUiQuery.MyChecks().takeIf { reference.kind == LocalRecordKind.FOOD_ORDER }
            else -> Unit
        }
        val food = recorded.food ?: return null
        return food.followUp?.takeIf { follow -> follow.canAppearIn(state.workflow) && when (originalAction) {
            LocalAction.FOOD_STATION_START, LocalAction.FOOD_STATION_READY, LocalAction.FOOD_CONFIRM_UNSTARTED,
            LocalAction.FOOD_DISCARD_STARTED -> follow is LocalFoodUiQuery.StationTasks
            else -> follow is LocalFoodUiQuery.Check && follow.orderId == food.orderId
        } }
    }
}
