package com.ukkera.pos.app

import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Quantity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update

/**
 * Cohesive internal coordinator owned by [LocalWorkflowController] for opening/discarding
 * forms, rebinding preserved form input, opening stock allocation counts, reference pickers,
 * line editing, field parsing, and SKU price preview controls.
 */
internal class WorkflowFormEditorCoordinator(
    private val context: WorkflowCoordinatorContext,
    private val currentFrozen: () -> LocalCommandIntent?,
    private val clearFrozen: () -> Unit,
    private val selectFood: (LocalFoodUiQuery, NavigationToken) -> Unit,
    private val returnKitchenBoard: (NavigationToken) -> Unit,
    private val restoreFoodInputForm: suspend (LocalFormInputContinuation, LocalWorkflowQuery, LocalWorkflowPage, LocalActionForm, WorkflowRequestTicket) -> LocalActionForm?,
    private val cancelActiveWork: () -> Unit,
    private val deactivateSupplierPhysical: () -> Unit,
) {
    /** Only a newly accepted protected page supplies the metadata for preserved unsent input. */
    suspend fun restoreFormInput(query: LocalWorkflowQuery, ticket: WorkflowRequestTicket): Boolean {
        val state = context.state
        val input = state.formInput ?: return true
        // A frozen request is recovered by its original ID/body; never prepare it as a new form.
        val page = state.page ?: return false
        val source = page.forms.singleOrNull { it.action == input.action && it.version == input.version }
        if (currentFrozen() != null || state.operationId != null || source == null)
            return restoreInputUnavailable(LocalServiceProblem.INVALID_INPUT)
        val form = restoreFoodInputForm(input, query, page, source, ticket)
        currentCoroutineContext().ensureActive()
        if (!context.isTicketCurrent(ticket) || context.currentQuery(null) != query || context.state.formInput !== input || context.state.page !== page) return false
        val rebound = form?.let { if (input.action in foodSelectionActions) input.rebindFreshFoodSelection(it) else input.rebind(it) }
        if (rebound == null) {
            if (context.state.readProblem == null) restoreInputUnavailable(
                if (input.action.workflow == LocalWorkflow.FOOD) LocalServiceProblem.FOOD_TARGET_UNAVAILABLE else LocalServiceProblem.INVALID_INPUT)
            return false
        }
        context.mutableState.update { it.copy(form = rebound, formInput = null) }
        return true
    }

    fun restoreInputUnavailable(problem: LocalServiceProblem): Boolean {
        context.mutableState.update { it.copy(page = null, form = null, foodPricePreview = null, foodPricePreviewProblem = null, readProblem = problem,
            foodUnavailable = if (it.workflow.usesFoodQueries) foodUnavailableReason(problem) else it.foodUnavailable) }
        context.permissionFailure(problem)
        return false
    }

    fun openForm(action: LocalAction, token: NavigationToken) {
        val state = context.state
        if (context.invoiceOnly && action != context.invoiceAction) return
        if (context.foodCashFinancialOnly && action !in foodCashFinancialUiActions) return
        if (context.foodChecksOnly && action !in foodCheckUiActions) return
        if (context.foodTableAssignmentsOnly && action != LocalAction.FOOD_ASSIGN_TABLE) return
        if (context.paymentCorrectionsOnly && action != LocalAction.PAYMENT_CLASSIFICATION_CORRECT) return
        if (context.customerReceiptsOnly && (action != LocalAction.RETAIL_CUSTOMER_RECEIPT ||
                state.workflow == LocalWorkflow.RETURNS)) return
        if (!context.accepts(token) || !state.canStart) return
        if (action in foodSelectionActions) return // A real menu choice must create the first serving.
        val descriptor = state.page?.forms?.singleOrNull { it.action == action } ?: return
        if (state.managerOrderContext && !descriptor.matchesManagerReassignment(state.search)) return
        if (!state.managerOrderContext && action == LocalAction.ORDER_REASSIGN) return
        if (action == LocalAction.FOOD_OFFER_HANDOFF) {
            val query = when (val body = state.page?.food?.body) {
                is LocalFoodUiBody.Check -> LocalFoodUiQuery.Recipients(body.check.orderId, body.check.orderStorageRevision)
                is LocalFoodUiBody.Recipients -> LocalFoodUiQuery.Recipients(body.orderId, body.orderStorageRevision)
                else -> return
            }
            selectFood(query, token) // Opening the picker performs no mutation and mints no ID.
            return
        }
        beginForm(descriptor)
    }

    fun beginForm(descriptor: LocalActionForm) {
        val state = context.state
        if (context.invoiceAction?.let { !descriptor.isInvoiceUiForm(it, state.reference) } == true) return
        if (context.foodCashFinancialOnly && !descriptor.isFoodCashFinancialUiForm(state.foodQuery, state.page?.food?.body)) return
        if (context.foodChecksOnly && !descriptor.isFoodCheckUiForm(state.foodQuery)) return
        if (context.foodTableAssignmentsOnly && !descriptor.isFoodTableAssignmentUiForm(state.foodQuery,
                state.page?.food?.body as? LocalFoodUiBody.Table)) return
        if (context.paymentCorrectionsOnly && !descriptor.matchesPaymentCorrectionUiForm(state.reference)) return
        val draft = if (descriptor.action.workflow == LocalWorkflow.FOOD) foodActionDraft(descriptor) else localFormDraft(descriptor)
        if (!draft.withinInputBound()) {
            context.mutableState.update { it.copy(issue = LocalInputIssue(tooLarge = true)) }
            return
        }
        clearFrozen()
        context.mutableState.update { cur -> cur.copy(form = draft,
            page = if (descriptor.openingAllocations != null) null else cur.page,
            openingCounts = descriptor.openingAllocations?.let { LocalOpeningCountDraft() },
            referencePicker = null, issue = null, stageProblem = null,
            operationId = null, operation = null, stageUncertain = false) }
        context.syncGuard()
    }

    /** Called after explicit discard confirmation if edits are dirty, never for staged operations. */
    fun discardForm(token: NavigationToken) {
        val state = context.state
        if (state.attachmentReviewRequired && state.formInput != null) {
            if (!context.acceptsEntry(token) || state.working || state.operationId != null || currentFrozen() != null) return
            context.mutableState.update { it.copy(formInput = null, openingCounts = null, readProblem = null) }
            context.syncGuard()
            return
        }
        if (!context.accepts(token) || state.working || state.formFrozen) return
        val countedOpening = state.form?.descriptor?.openingAllocations != null
        context.mutableState.update { it.copy(form = null, foodPricePreview = null, foodPricePreviewProblem = null, openingCounts = null, referencePicker = null, issue = null, stageProblem = null) }
        context.syncGuard()
        if (countedOpening) context.load(null, false) // The editor retained only its current source page, not a hidden old census.
        else if (context.state.kitchenBoardOrigin != null) returnKitchenBoard(context.runtime.navigator.token())
    }

    /** Page reads never replace counts or the selected prospective receipt. They must rejoin
     * the same complete approval group and SKU revision; failure keeps a blocked private draft. */
    fun readOpeningAllocations(token: NavigationToken, nextPage: Boolean = false) {
        val state = context.state
        if (!context.accepts(token) || state.working || state.formFrozen) return
        val form = state.form ?: return
        val previous = form.descriptor.openingAllocations ?: return
        if (state.openingCounts == null) return
        val cursor = if (nextPage) previous.nextCursor ?: return else null
        val query = LocalWorkflowQuery(LocalWorkflow.INVENTORY,
            reference = LocalRecordReference(LocalRecordKind.SKU, previous.query.skuId, parentId = previous.query.basisId),
            cursor = cursor, inventory = LocalInventorySection.OPENING, openingAllocations = previous.query)
        context.runWork(LocalWorkBusy.READING, null) { ticket ->
            context.mutableState.update { it.copy(form = it.form?.copy(confirmed = false),
                openingCounts = it.openingCounts?.copy(sourceProblem = LocalServiceProblem.UNAVAILABLE)) }
            val result = try { context.gateway.read(query) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { LocalReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE) }
            currentCoroutineContext().ensureActive()
            if (!context.isTicketCurrent(ticket) || context.state.form?.descriptor?.openingAllocations?.query != previous.query) return@runWork
            val page = (result as? LocalReadResult.Available)?.page
            val source = page?.openingAllocations
            val expectedOffset = if (nextPage) previous.offset + previous.rows.size else 0
            if (page == null || page.workflow != LocalWorkflow.INVENTORY || source == null || source.query != previous.query ||
                source.allocationIds != previous.allocationIds || source.offset != expectedOffset || page.nextCursor != source.nextCursor) {
                openingReadUnavailable((result as? LocalReadResult.Unavailable)?.problem ?: LocalServiceProblem.UNAVAILABLE)
                return@runWork
            }
            val currentForm = context.state.form ?: return@runWork
            context.mutableState.update { it.copy(form = currentForm.copy(
                descriptor = currentForm.descriptor.copy(openingAllocations = snapshotOpeningAllocations(source)), confirmed = false),
                openingCounts = it.openingCounts?.copy(sourceProblem = null), issue = null) }
        }
    }

    fun openingReadUnavailable(problem: LocalServiceProblem) {
        context.mutableState.update { it.copy(form = it.form?.copy(confirmed = false),
            openingCounts = it.openingCounts?.copy(sourceProblem = problem)) }
        context.permissionFailure(problem) // Revocation/logout still clears private material as before.
    }

    fun countOpeningAllocation(allocationId: DomainId, token: NavigationToken) {
        val state = context.state
        if (!context.accepts(token) || state.working || state.formFrozen) return
        val form = state.form ?: return
        val counts = state.openingCounts ?: return
        if (counts.sourceProblem != null) return
        val source = form.descriptor.openingAllocations ?: return
        val row = source.rows.singleOrNull { it.allocationId == allocationId } ?: return
        val field = form.descriptor.fields.filterIsInstance<LocalFormField.Lines>().singleOrNull() ?: return
        if (form.lines.any { openingAllocationId(it) == allocationId }) return // Additional slices use the explicit split control.
        if (form.lines.size >= field.maximumLines) {
            context.mutableState.update { it.copy(issue = LocalInputIssue(tooLarge = true)) }
            return
        }
        val serial = (row.initialLine.values.singleOrNull { it.field == LocalField.TRACKING }?.value as? LocalScalarValue.Choice)?.code == "SERIAL"
        val initial = LocalInputLine(DomainId.random(), row.initialLine.values.map { value ->
            if (serial && value.field == LocalField.SERIAL_ID) LocalScalarInput(value.field, LocalScalarValue.Identifier(DomainId.random()))
            else value
        })
        val line = localDraftLine(field.columns, initial)
        val updated = form.copy(lines = form.lines + line, confirmed = false, dirty = true)
        applyDraft(updated)
        if (context.state.form === updated) context.mutableState.update { it.copy(openingCounts = counts.copy(
            zeroAllocations = counts.zeroAllocations - allocationId,
            lineOffset = (updated.lines.lastIndex / LocalOpeningAllocationPage.PAGE_SIZE) * LocalOpeningAllocationPage.PAGE_SIZE)) }
    }

    fun confirmOpeningZero(allocationId: DomainId, zero: Boolean, token: NavigationToken) {
        val state = context.state
        if (!context.accepts(token) || state.working || state.formFrozen) return
        val form = state.form ?: return
        val counts = state.openingCounts ?: return
        val source = form.descriptor.openingAllocations ?: return
        if (counts.sourceProblem != null || source.rows.none { it.allocationId == allocationId } ||
            form.lines.any { openingAllocationId(it) == allocationId }) return
        // Existing positive or unfinished slices must first be explicitly removed. This
        // checkbox never deletes them, and removing their last slice never selects zero.
        context.mutableState.update { it.copy(form = form.copy(confirmed = false, dirty = true),
            openingCounts = counts.copy(zeroAllocations = if (zero) counts.zeroAllocations + allocationId else counts.zeroAllocations - allocationId),
            issue = null, stageProblem = null) }
        context.syncGuard()
    }

    fun pageOpeningSlices(token: NavigationToken, nextPage: Boolean) {
        val state = context.state
        if (!context.accepts(token) || state.working || state.formFrozen) return
        val form = state.form ?: return
        val counts = state.openingCounts ?: return
        val offset = if (nextPage) counts.lineOffset + LocalOpeningAllocationPage.PAGE_SIZE else 0
        if (offset != 0 && offset >= form.lines.size) return
        context.mutableState.update { it.copy(openingCounts = counts.copy(lineOffset = offset)) }
    }

    fun openReferencePicker(field: LocalField, token: NavigationToken, lineId: DomainId? = null) {
        if (context.invoiceMatchingOnly) return // Only fixed choices from this invoice; no directory discovery.
        val state = context.state
        if (!context.accepts(token) || state.working || state.formFrozen) return
        val form = state.form ?: return
        val column = if (lineId == null) form.descriptor.fields.filterIsInstance<LocalFormField.Scalar>().find { it.field == field }
            else form.descriptor.fields.filterIsInstance<LocalFormField.Lines>().singleOrNull()?.columns?.find { it.field == field }
        if (column == null || column.readOnly || lineId != null && form.lines.none { it.lineId == lineId }) return
        val source = column.referenceSource ?: return
        context.mutableState.update { it.copy(referencePicker = LocalReferencePickerState(field, lineId, column.label, source)) }
        readReferences(LocalReferenceQuery(source))
    }

    fun closeReferencePicker(token: NavigationToken) {
        val state = context.state
        if (!context.accepts(token) || state.formFrozen || state.referencePicker == null) return
        context.mutableState.update { it.copy(referencePicker = null) }
        // Only cancel this read. Neither a command nor its journal is owned by the dialog.
        if (context.state.busy == LocalWorkBusy.REFERENCES) cancelActiveWork()
    }

    fun changeReferenceId(value: String, token: NavigationToken) {
        val state = context.state
        if (!context.accepts(token) || state.working || value.length > 36) return
        val picker = state.referencePicker ?: return
        context.mutableState.update { it.copy(referencePicker = picker.copy(exactIdText = value, invalidId = false)) }
    }

    fun referencePage(token: NavigationToken, next: Boolean = false, exact: Boolean = false) {
        val state = context.state
        if (!context.accepts(token) || state.working || state.formFrozen || next && exact) return
        val picker = state.referencePicker ?: return
        val id = if (exact) try { DomainId(picker.exactIdText.trim()) } catch (_: IllegalArgumentException) {
            context.mutableState.update { it.copy(referencePicker = picker.copy(invalidId = true)) }
            return
        } else null
        val after = if (next) picker.page?.nextAfter ?: return else null
        readReferences(LocalReferenceQuery(picker.source, after, id))
    }

    private fun readReferences(query: LocalReferenceQuery) {
        if (context.invoiceMatchingOnly) return
        val state = context.state
        val picker = state.referencePicker ?: return
        if (picker.source != query.source || state.form == null) return
        context.mutableState.update { it.copy(referencePicker = picker.copy(requested = query, page = null,
            problem = null, invalidId = false)) }
        context.runWork(LocalWorkBusy.REFERENCES, null) { ticket ->
            val result = context.gateway.references(query)
            currentCoroutineContext().ensureActive()
            val actual = context.state.referencePicker
            if (!context.isTicketCurrent(ticket) || actual?.requested != query || actual.field != picker.field || actual.lineId != picker.lineId) return@runWork
            when (result) {
                is LocalReferenceResult.Available -> {
                    if (result.page.query != query) referenceUnavailable(LocalServiceProblem.UNAVAILABLE)
                    else context.mutableState.update { it.copy(referencePicker = actual.copy(
                        page = result.page.copy(choices = result.page.choices.toList()), problem = null)) }
                }
                is LocalReferenceResult.Unavailable -> referenceUnavailable(result.problem)
            }
        }
    }

    fun referenceUnavailable(problem: LocalServiceProblem) {
        context.state.referencePicker?.let { picker ->
            context.mutableState.update { it.copy(referencePicker = picker.copy(page = null, problem = problem)) }
        }
        context.permissionFailure(problem)
    }

    fun chooseReference(choice: LocalReferenceChoice, token: NavigationToken) {
        val state = context.state
        if (!context.accepts(token) || state.working || state.formFrozen) return
        val picker = state.referencePicker ?: return
        if (picker.page?.choices?.none { it == choice } != false || !picker.source.accepts(choice.reference)) return
        edit(picker.field, LocalDraftValue(selected = LocalScalarValue.Reference(choice.reference), referenceLabel = choice.label), token, picker.lineId)
        context.mutableState.update { it.copy(referencePicker = null) }
    }

    fun edit(field: LocalField, value: LocalDraftValue, token: NavigationToken, lineId: DomainId? = null) {
        val state = context.state
        if (!context.acceptsEdit(token) || state.working || state.formFrozen) return
        val form = state.form ?: return
        val column = if (lineId == null) form.descriptor.fields.filterIsInstance<LocalFormField.Scalar>().find { it.field == field }
            else form.descriptor.fields.filterIsInstance<LocalFormField.Lines>().singleOrNull()?.columns?.find { it.field == field }
        if (column == null || column.readOnly || value.text.length > column.maximumCharacters) return
        val confirmed = form.confirmed && keepConfirmationOnEdit(form)
        val updated = if (lineId == null) form.copy(values = form.values + (field to value), confirmed = confirmed, dirty = true)
            else {
                if (form.lines.none { it.lineId == lineId }) return
                form.copy(lines = form.lines.map { line ->
                    if (line.lineId != lineId) line
                    else if (form.descriptor.action in foodSelectionActions && field == LocalField.FOOD_SERVING_COUNT)
                        line.withFoodServingCount(value)
                    else line.copy(values = line.values + (field to value))
                },
                    confirmed = confirmed, dirty = true)
            }
        applyDraft(if (lineId == null && field == LocalField.CHANNEL) updated.withFoodDeliveryChannelCleanup() else updated)
    }

    fun addLine(token: NavigationToken) {
        val state = context.state
        if (!context.accepts(token) || state.working || state.formFrozen) return
        val form = state.form ?: return
        val field = form.descriptor.fields.filterIsInstance<LocalFormField.Lines>().singleOrNull() ?: return
        if (field.allowBlankLines && form.lines.size < field.maximumLines) applyDraft(form.copy(
            lines = form.lines + localDraftLine(field.columns), confirmed = form.confirmed && keepConfirmationOnEdit(form), dirty = true))
    }

    fun duplicateLine(lineId: DomainId, token: NavigationToken) {
        val state = context.state
        if (!context.accepts(token) || state.working || state.formFrozen) return
        val form = state.form ?: return
        val field = form.descriptor.fields.filterIsInstance<LocalFormField.Lines>().singleOrNull() ?: return
        if (!field.allowDuplicateLines || form.lines.size >= field.maximumLines) return
        val original = form.lines.singleOrNull { it.lineId == lineId } ?: return
        if (form.descriptor.action in foodSelectionActions) {
            val count = original.values[LocalField.FOOD_SERVING_COUNT]?.foodServingCount() ?: return
            if (count !in 1..8 || form.foodServingCount()?.let { it + count <= 8 } != true) return
        }
        // Metadata stays bound to the approved allocation; no source/operation ID is reused.
        val serializedReceipt = form.descriptor.action in setOf(LocalAction.RECEIPT_POST, LocalAction.STOCK_OPENING) &&
            (original.values[LocalField.TRACKING]?.selected as? LocalScalarValue.Choice)?.code == "SERIAL"
        val copiedValues = when {
            form.descriptor.action == LocalAction.ARRIVAL_RECORD -> original.values + mapOf(
                LocalField.SOURCE_ID to LocalDraftValue(DomainId.random().value, inputIdentityOrigin = LocalInputIdentityOrigin.CREATED),
                LocalField.CUSTODY_UNIT_ID to LocalDraftValue(DomainId.random().value, inputIdentityOrigin = LocalInputIdentityOrigin.CREATED),
                LocalField.SERIAL_ID to LocalDraftValue(), LocalField.SERIAL_CODE to LocalDraftValue(),
                LocalField.EXPECTED_SERIAL_REGISTRATION_REVISION to LocalDraftValue(), LocalField.QUANTITY to LocalDraftValue())
            serializedReceipt -> original.values + mapOf(
                LocalField.SERIAL_ID to LocalDraftValue(DomainId.random().value), LocalField.SERIAL_CODE to LocalDraftValue())
            else -> original.values.toMap()
        }
        val values = if (form.descriptor.openingAllocations != null) copiedValues + mapOf(
            LocalField.QUANTITY to LocalDraftValue(if (serializedReceipt) "1" else ""),
            LocalField.ORIGINAL_OWNED_VALUE to LocalDraftValue()) else copiedValues
        val duplicated = original.copy(lineId = DomainId.random(), values = values, foodPortionIds = emptyList()).let { line ->
            if (form.descriptor.action in foodSelectionActions)
                line.withFoodServingCount(values[LocalField.FOOD_SERVING_COUNT] ?: LocalDraftValue("1")) else line
        }
        val updated = form.copy(lines = form.lines + duplicated,
            confirmed = false, dirty = true)
        applyDraft(updated)
        if (context.state.form === updated) context.state.openingCounts?.let { counts ->
            context.mutableState.update { it.copy(openingCounts = counts.copy(
                lineOffset = (updated.lines.lastIndex / LocalOpeningAllocationPage.PAGE_SIZE) * LocalOpeningAllocationPage.PAGE_SIZE)) }
        }
    }

    fun removeLine(lineId: DomainId, token: NavigationToken) {
        val state = context.state
        if (!context.accepts(token) || state.working || state.formFrozen) return
        val form = state.form ?: return
        val field = form.descriptor.fields.filterIsInstance<LocalFormField.Lines>().singleOrNull() ?: return
        if (form.lines.size <= field.minimumLines || form.lines.none { it.lineId == lineId }) return
        val updated = form.copy(lines = form.lines.filterNot { it.lineId == lineId },
            confirmed = form.confirmed && keepConfirmationOnEdit(form), dirty = true)
        applyDraft(updated)
        if (context.state.form === updated) context.state.openingCounts?.let { counts ->
            val lastPage = if (updated.lines.isEmpty()) 0 else (updated.lines.lastIndex / LocalOpeningAllocationPage.PAGE_SIZE) * LocalOpeningAllocationPage.PAGE_SIZE
            context.mutableState.update { it.copy(openingCounts = counts.copy(lineOffset = minOf(counts.lineOffset, lastPage))) }
        }
    }

    /** Opening stock/debt or a value-bound allowance needs review after every draft change. */
    private fun keepConfirmationOnEdit(form: LocalFormDraft): Boolean =
        form.descriptor.action.workflow != LocalWorkflow.FOOD &&
            form.descriptor.action !in setOf(LocalAction.STOCK_OPENING, LocalAction.RECEIVING_APPROVE,
                LocalAction.SUPPLIER_OPENING_RECORD)

    fun confirmForm(confirmed: Boolean, token: NavigationToken) {
        val state = context.state
        if (!context.acceptsEdit(token) || state.working || state.formFrozen) return
        if (confirmed && state.form?.descriptor?.openingAllocations != null && !state.openingCanSave) return
        state.form?.let { applyDraft(it.copy(confirmed = confirmed, dirty = true)) }
    }

    fun applyDraft(draft: LocalFormDraft) {
        if (!draft.withinInputBound()) context.mutableState.update { it.copy(issue = LocalInputIssue(tooLarge = true)) }
        else {
            val previous = context.state.form
            val sameInput = previous != null && previous.descriptor == draft.descriptor &&
                previous.values == draft.values && previous.lines == draft.lines
            context.mutableState.update { cur -> cur.copy(form = draft, issue = null, stageProblem = null,
                foodPricePreview = cur.foodPricePreview.takeIf { sameInput },
                foodPricePreviewProblem = cur.foodPricePreviewProblem.takeIf { sameInput }) }
        }
        context.syncGuard()
    }

    fun parseFields(fields: List<LocalFormField.Scalar>, values: Map<LocalField, LocalDraftValue>, lineId: DomainId? = null): List<LocalScalarInput>? {
        val parsed = mutableListOf<LocalScalarInput>()
        for (field in fields) when (val value = parseLocalInput(field, values[field.field] ?: LocalDraftValue())) {
            is LocalParsedValue.Value -> parsed += LocalScalarInput(field.field, value.value)
            LocalParsedValue.Omitted -> Unit
            LocalParsedValue.Invalid -> {
                context.mutableState.update { it.copy(issue = LocalInputIssue(field.field, lineId)) }
                return null
            }
        }
        return parsed
    }

    fun changePriceQuantity(value: String, token: NavigationToken) {
        val state = context.state
        if (!context.accepts(token) || state.working || state.form != null || state.formFrozen || value.length > 32) return
        val draft = state.priceDraft ?: return
        if (state.page?.priceControls != draft.controls) return
        context.mutableState.update { it.copy(priceDraft = draft.copy(quantity = value, issue = null)) }
    }

    fun changePriceChannel(channel: String, token: NavigationToken) {
        val state = context.state
        if (!context.accepts(token) || state.working || state.form != null || state.formFrozen ||
            channel !in setOf("COUNTER", "DINE_IN", "TAKEAWAY", "DELIVERY")) return
        val draft = state.priceDraft ?: return
        if (state.page?.priceControls != draft.controls) return
        context.mutableState.update { it.copy(priceDraft = draft.copy(channel = channel, issue = null)) }
    }

    /** A protected read only: no operation ID, durable intent, price math or quote reservation. */
    fun previewPrice(token: NavigationToken) {
        val state = context.state
        if (!context.accepts(token) || state.working || state.form != null || state.formFrozen ||
            state.workflow != LocalWorkflow.CATALOG) return
        val draft = state.priceDraft ?: return
        if (state.page?.priceControls != draft.controls) return
        val quantity = try {
            LocalScalarValue.Decimal(normalizeLocalNumber(draft.quantity)).also {
                require(Quantity.parse(draft.controls.unitId, it.canonical, draft.controls.quantityScale).scaled > 0L)
            }
        } catch (_: IllegalArgumentException) {
            context.mutableState.update { it.copy(priceDraft = draft.copy(issue = LocalField.QUANTITY)) }
            return
        } catch (_: ArithmeticException) {
            // A valid decimal can still exceed the exact scaled-Long quantity boundary.
            context.mutableState.update { it.copy(priceDraft = draft.copy(issue = LocalField.QUANTITY)) }
            return
        }
        val channel = draft.channel
        if (channel == null) {
            context.mutableState.update { it.copy(priceDraft = draft.copy(issue = LocalField.CHANNEL)) }
            return
        }
        val preview = LocalPricePreviewQuery(draft.controls.skuId, channel, quantity)
        deactivateSupplierPhysical()
        context.mutableState.update { it.copy(reference = LocalRecordReference(LocalRecordKind.SKU, draft.controls.skuId), search = "",
            pricePreview = preview, priceDraft = draft.copy(issue = null)) }
        context.load(null, false)
    }
}

private fun openingAllocationId(line: LocalDraftLine): DomainId? = try {
    line.values[LocalField.ALLOCATION_ID]?.text?.let(::DomainId)
} catch (_: IllegalArgumentException) { null }

/** Exact entered base quantity only. Blank/invalid/zero is unfinished, never an inferred zero. */
private fun positiveOpeningQuantity(line: LocalDraftLine): Quantity? = try {
    val unit = line.values[LocalField.UNIT]?.text?.let(::DomainId)
    val scale = line.values[LocalField.QUANTITY_SCALE]?.text?.toIntOrNull()
    val count = line.values[LocalField.QUANTITY]?.text
    if (unit == null || scale == null || scale !in 0..6 || count == null) null
    else Quantity.parse(unit, normalizeLocalNumber(count), scale).takeIf { it.scaled > 0 }
} catch (_: IllegalArgumentException) { null } catch (_: ArithmeticException) { null }

internal fun countedOpeningProgress(form: LocalFormDraft?, counts: LocalOpeningCountDraft?): LocalOpeningCountProgress? {
    val draft = form ?: return null
    val source = draft.descriptor.openingAllocations ?: return null
    val ids = source.allocationIds.toSet()
    val zeros = counts?.zeroAllocations.orEmpty()
    val groups = draft.lines.groupBy(::openingAllocationId)
    val positive = groups.filter { (id, slices) -> id != null && id in ids && slices.all { positiveOpeningQuantity(it) != null } }
        .keys.filterNotNull().toSet()
    val positiveSlices = draft.lines.count { positiveOpeningQuantity(it) != null }
    val completed = zeros + positive
    val complete = counts != null && zeros.all { it in ids && it !in groups } && groups.keys.all { it != null && it in ids } &&
        completed == ids && positiveSlices == draft.lines.size
    return LocalOpeningCountProgress(ids.size, zeros.count { it in ids }, positive.size,
        ids.count { it !in completed }, positiveSlices,
        complete && counts?.sourceProblem == null && positiveSlices in 1..LocalOpeningAllocationPage.MAX_POSITIVE_LINES)
}
