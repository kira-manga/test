package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.security.CompanyBusinessPublicationPhase
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import com.ukkera.pos.app.resources.*

/** No native reviews, jobs, credentials or authorizations survive in this entry-owned holder. */
internal class LocalFoodConfigurationEntryDrafts {
    val lifetime = LocalConfigurationEntryLifetime()
    val retainedActionId = mutableStateOf<DomainId?>(null)
    val recipeEditor = mutableStateOf<FoodRecipeEditor?>(null)
    val stationEditor = mutableStateOf<FoodStationEditor?>(null)
    val routeEditor = mutableStateOf<FoodRouteEditor?>(null)
    val activationHeld = mutableStateOf(false)
    val notice = mutableStateOf<LocalText?>(null)
    val uncertainOperationId = mutableStateOf<OperationId?>(null)
    val hasDraft: Boolean get() = recipeEditor.value != null || stationEditor.value?.hidden == false || routeEditor.value?.hidden == false

    fun retireAttachment() {
        lifetime.retire()
        // A submitted body's identity/content is immutable; only unstaged approval is cleared.
        stationEditor.value = stationEditor.value?.let { if (it.frozen) it else it.copy(confirmed = false) }
        routeEditor.value = routeEditor.value?.let { if (it.frozen) it else it.copy(confirmed = false) }
    }

    fun clear(denied: Boolean = false) {
        try { lifetime.retire(denied) }
        finally {
            recipeEditor.value = null; stationEditor.value = null; routeEditor.value = null
            retainedActionId.value = null; activationHeld.value = false; notice.value = null; uncertainOperationId.value = null
        }
    }
}

/** Connected finite setup, active local entries only. This is not full food/local go-live completion. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalFoodConfigurationCard(runtime: UkkeraRuntime, token: NavigationToken,
    drafts: LocalFoodConfigurationEntryDrafts, parentReady: Boolean,
    mayStartNew: Boolean, guardChanged: (draft: Boolean, working: Boolean) -> Unit,
    employeeAccessDenied: () -> Unit,
    activationStaged: (NavigationToken) -> Unit,
    workHost: PublicationCardWorkHost? = null) {
    val session = runtime.localSessionFor(token) ?: return
    val runtimePresentation by runtime.presentation.collectAsState()
    val attachmentKey = runtimePresentation.localAttachment
    val presentationIdentity = drafts.lifetime.identity
    val gateway = remember(session, attachmentKey) { session.companyCatalog.foodConfiguration }
    val language = LocalAppLanguage.current
    if (!gateway.configured) {
        Notice(posResolvedText(language, Res.string.pos_food_genuine_local_food_configuration_is_en, Res.string.pos_food_genuine_local_food_configuration_is_ar), info = true)
        return
    }
    val fallbackScope = rememberCoroutineScope()
    val effectiveWorkHost = workHost ?: remember(fallbackScope) { PublicationCardWorkHost(fallbackScope) }
    val cardWorkKey = "food-configuration"
    val hostWorking by effectiveWorkHost.isWorking(cardWorkKey).collectAsState()
    val latestToken by rememberUpdatedState(token)
    val latestParentReady by rememberUpdatedState(parentReady)
    val latestMayStartNew by rememberUpdatedState(mayStartNew)
    val latestGuard by rememberUpdatedState(guardChanged)
    val latestStaged by rememberUpdatedState(activationStaged)
    val latestEmployeeAccessDenied by rememberUpdatedState(employeeAccessDenied)
    var alive by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf(true) }
    var generation by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableLongStateOf(0L) }
    var localWorking by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf(false) }
    val working = localWorking || hostWorking
    var work by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf<Job?>(null) }
    var retainedActionId by drafts.retainedActionId
    var pendingRefreshRequested by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf(false) }
    // A failed initial read stays visible until explicit refresh. The sibling card's
    // busy/ready transitions must not create an automatic retry loop.
    var initialStatusRequested by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf(drafts.lifetime.accessDenied) }
    var status by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf<LocalFoodConfigurationStatus?>(null) }
    var retainedPage by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableIntStateOf(0) }
    var selectedTab by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableIntStateOf(0) }
    var stagedNeedsPending by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf(false) }
    var recipeEditor by drafts.recipeEditor
    var stationEditor by drafts.stationEditor
    var routeEditor by drafts.routeEditor
    var picker by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf<FoodSetupPicker?>(null) }
    var review by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf<LocalFoodRecipeReview?>(null) }
    var completed by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf<LocalFoodRecipeCompleted?>(null) }
    var activationHeld by drafts.activationHeld
    var problem by remember(session, token.entryId, attachmentKey, presentationIdentity) {
        mutableStateOf<LocalServiceProblem?>(LocalServiceProblem.DENIED.takeIf { drafts.lifetime.accessDenied })
    }
    var nativeProblem by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf<SelfOwnedInstallationFailureV1?>(null) }
    var notice by drafts.notice
    var uncertainOperationId by drafts.uncertainOperationId
    // Ephemeral only: no saveable state, journal, request, logs or employee-password reuse.
    var headLogin by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf("") }
    var headSecret by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf("") }
    var exactApproved by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf(false) }

    LaunchedEffect(recipeEditor != null, review != null, completed != null, stationEditor?.hidden, routeEditor?.hidden) {
        when {
            stationEditor?.hidden == false -> selectedTab = 1
            routeEditor?.hidden == false -> selectedTab = 2
            recipeEditor != null || review != null || completed != null -> selectedTab = 0
        }
    }

    fun entryOwns(): Boolean = drafts.lifetime.isCurrent(presentationIdentity) &&
        runtime.ownsLocalAttachment(session, latestToken, attachmentKey)
    fun owns(): Boolean = alive && entryOwns()
    fun callbackCurrent(): Boolean = owns() && runtime.navigator.isCurrent(latestToken)
    fun editorReady(): Boolean = callbackCurrent() && !working && latestParentReady
    fun mayCreate(): Boolean = editorReady() && latestMayStartNew && recipeEditor == null && stationEditor == null &&
        routeEditor == null && review == null && picker == null && !activationHeld && status != null
    fun selectionAllowed(selection: FoodSetupSelection): Boolean = when (selection) {
        FoodSetupSelection.Output -> recipeEditor?.frozen == false
        is FoodSetupSelection.ChoicePricingSku -> recipeEditor?.let { !it.frozen && it.output != null && it.choices.any { choice -> choice.choiceId == selection.choiceId } } == true
        is FoodSetupSelection.Ingredient -> recipeEditor?.let { !it.frozen && it.choices.any { choice ->
            choice.choiceId == selection.choiceId && choice.ingredients.any { component -> component.id == selection.componentId }
        } } == true
        FoodSetupSelection.RouteRecipe -> routeEditor?.let { !it.frozen && it.expectedStorageRevision == null } == true
        FoodSetupSelection.Warehouse -> routeEditor?.frozen == false
        is FoodSetupSelection.RouteStation -> routeEditor?.let { !it.frozen && selection.routeKey in it.recipe?.routeKeys.orEmpty() } == true
        FoodSetupSelection.EditStation, FoodSetupSelection.EditRoute -> recipeEditor == null && stationEditor == null && routeEditor == null &&
            review == null && !activationHeld && latestMayStartNew && status != null
    }
    fun syncGuard() { if (owns()) latestGuard(recipeEditor != null || stationEditor?.hidden == false ||
        routeEditor?.hidden == false || picker != null || review != null, working) }
    fun unavailable(value: LocalServiceProblem, native: SelfOwnedInstallationFailureV1? = null) {
        if (value == LocalServiceProblem.DENIED) {
            headLogin = ""; headSecret = ""; exactApproved = false
            if (native != SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED) {
                latestEmployeeAccessDenied()
                return
            }
        }
        problem = value; nativeProblem = native
        if (value == LocalServiceProblem.SESSION_ENDED) runtime.localSessionEnded(session)
    }
    fun adopt(result: LocalFoodRecipeResult) {
        when (result) {
            is LocalFoodRecipeResult.Review -> {
                retainedActionId = result.review.displayAction.originalActionId
                review = result.review; completed = null; recipeEditor = null; picker = null
                headLogin = result.review.displayAction.headLogin; headSecret = ""; exactApproved = false
            }
            is LocalFoodRecipeResult.Completed -> {
                retainedActionId = result.publication.originalActionId
                completed = result.publication; review = null; recipeEditor = null; picker = null
                headLogin = ""; headSecret = ""; exactApproved = false
                uncertainOperationId = null
                notice = posLocalText(Res.string.pos_food_original_head_signing_completed_reci_en, Res.string.pos_food_original_head_signing_completed_reci_ar)
            }
            is LocalFoodRecipeResult.Unavailable -> unavailable(result.problem, result.nativeReason)
        }
    }
    fun runAction(secret: CharArray? = null, statusRead: Boolean = false, body: suspend (markStaged: () -> Unit) -> Unit): Boolean {
        if (!(if (statusRead) owns() && runtime.navigator.isStructurallyCurrent(latestToken) && !working && latestParentReady else editorReady())) { secret?.fill('\u0000'); return false }
        localWorking = true; problem = null; nativeProblem = null
        val ticket = ++generation
        var stagedCompleted = false
        syncGuard()
        val launched = effectiveWorkHost.launch(
            cardKey = cardWorkKey,
            secret = secret,
            onFinally = {
                if (owns() && generation == ticket) {
                    localWorking = false; work = null; syncGuard()
                    // Register the read's navigation owner AFTER our critical guard unwinds.
                    if (stagedCompleted || pendingRefreshRequested) { pendingRefreshRequested = false; latestStaged(runtime.navigator.token()) }
                } else if (!alive && entryOwns()) {
                    localWorking = false; work = null
                    latestGuard(drafts.hasDraft, false)
                    if (stagedCompleted) latestStaged(runtime.navigator.token())
                }
            },
        ) {
            try { if (owns() && generation == ticket) body { stagedCompleted = true }; currentCoroutineContext().ensureActive() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: FoodSetupReadFailure) { if (owns() && generation == ticket) unavailable(failure.problem) }
            catch (_: IllegalArgumentException) { if (owns() && generation == ticket) unavailable(LocalServiceProblem.INVALID_INPUT) }
            catch (_: Exception) { if (owns() && generation == ticket) unavailable(LocalServiceProblem.UNAVAILABLE) }
        }
        if (launched == null) {
            localWorking = false; syncGuard()
            return false
        }
        work = launched
        return true
    }
    fun readStatus() {
        val started = runAction(statusRead = true) {
            val result = gateway.status()
            currentCoroutineContext().ensureActive()
            if (owns()) when (result) {
                is LocalFoodConfigurationStatusResult.Available -> {
                    drafts.lifetime.accessObserved(); status = result.status; retainedPage = 0
                }
                is LocalFoodConfigurationStatusResult.Unavailable -> { status = null; unavailable(result.problem, result.nativeReason) }
            }
        }
        if (started) initialStatusRequested = true
    }
    suspend fun selectedDetail(kind: LocalFoodConfigurationSourceKind, id: DomainId): LocalFoodConfigurationDetail {
        val result = gateway.source(kind, id)
        currentCoroutineContext().ensureActive()
        return when (result) {
            is LocalFoodConfigurationReadResult.Detail -> result.detail ?: throw FoodSetupReadFailure(LocalServiceProblem.INVALID_INPUT)
            is LocalFoodConfigurationReadResult.Unavailable -> throw FoodSetupReadFailure(result.problem)
            is LocalFoodConfigurationReadResult.Page -> throw FoodSetupReadFailure(LocalServiceProblem.UNAVAILABLE)
        }
    }
    fun readPicker(selection: FoodSetupSelection, after: DomainId? = null, append: Boolean = false) {
        if (!editorReady() || !selectionAllowed(selection)) return
        runAction {
            val result = gateway.sources(selection.kind, after)
            currentCoroutineContext().ensureActive()
            if (owns()) when (result) {
                is LocalFoodConfigurationReadResult.Page -> {
                    if (result.page.kind != selection.kind) unavailable(LocalServiceProblem.UNAVAILABLE)
                    else {
                        val existing = if (append && picker?.selection == selection) picker?.page?.labels.orEmpty() else emptyList()
                        val merged = (existing + result.page.labels).distinctBy { it.id }
                        picker = FoodSetupPicker(selection, result.page.copy(labels = merged))
                    }
                }
                is LocalFoodConfigurationReadResult.Unavailable -> unavailable(result.problem)
                is LocalFoodConfigurationReadResult.Detail -> unavailable(LocalServiceProblem.UNAVAILABLE)
            }
        }
    }
    fun choose(selection: FoodSetupSelection, row: LocalFoodConfigurationLabel) {
        if (!editorReady() || !selectionAllowed(selection) || picker?.selection != selection || picker?.page?.labels?.none { it == row } != false) return
        runAction {
            val detail = selectedDetail(selection.kind, row.id)
            if (detail.storageRevision() != row.storageRevision) throw FoodSetupReadFailure(LocalServiceProblem.RETRY_LATER)
            when (selection) {
                FoodSetupSelection.Output -> {
                    val source = (detail as? LocalFoodConfigurationDetail.Sku)?.source ?: throw FoodSetupReadFailure(LocalServiceProblem.INVALID_INPUT)
                    if (!source.foodOutput()) throw FoodSetupReadFailure(LocalServiceProblem.INVALID_INPUT)
                    if (owns()) recipeEditor = recipeEditor?.copy(output = source)
                }
                is FoodSetupSelection.ChoicePricingSku -> {
                    val source = (detail as? LocalFoodConfigurationDetail.Sku)?.source ?: throw FoodSetupReadFailure(LocalServiceProblem.INVALID_INPUT)
                    val out = recipeEditor?.output ?: throw FoodSetupReadFailure(LocalServiceProblem.INVALID_INPUT)
                    if (!source.foodPricingFor(out)) throw FoodSetupReadFailure(LocalServiceProblem.INVALID_INPUT)
                    if (owns()) recipeEditor = recipeEditor?.let { editor ->
                        editor.copy(choices = editor.choices.map { choice ->
                            if (choice.choiceId == selection.choiceId) choice.copy(pricingSku = source) else choice
                        })
                    }
                }
                is FoodSetupSelection.Ingredient -> {
                    val source = (detail as? LocalFoodConfigurationDetail.Sku)?.source ?: throw FoodSetupReadFailure(LocalServiceProblem.INVALID_INPUT)
                    if (!source.rawIngredient()) throw FoodSetupReadFailure(LocalServiceProblem.INVALID_INPUT)
                    if (owns()) recipeEditor = recipeEditor?.let { editor ->
                        editor.copy(choices = editor.choices.map { choice ->
                            if (choice.choiceId != selection.choiceId) choice
                            else choice.copy(ingredients = choice.ingredients.map {
                                if (it.id == selection.componentId) it.copy(sku = source) else it
                            })
                        })
                    }
                }
                FoodSetupSelection.RouteRecipe -> {
                    val source = (detail as? LocalFoodConfigurationDetail.Recipe)?.source ?: throw FoodSetupReadFailure(LocalServiceProblem.INVALID_INPUT)
                    if (!source.active || source.routeKeys.size !in 1..8) throw FoodSetupReadFailure(LocalServiceProblem.NOT_IMPLEMENTED)
                    if (owns()) routeEditor = routeEditor?.copy(recipe = source, targets = emptyMap(), confirmed = false)
                }
                FoodSetupSelection.Warehouse -> {
                    val source = (detail as? LocalFoodConfigurationDetail.Warehouse)?.source ?: throw FoodSetupReadFailure(LocalServiceProblem.INVALID_INPUT)
                    if (!source.active) throw FoodSetupReadFailure(LocalServiceProblem.INVALID_INPUT)
                    if (owns()) routeEditor = routeEditor?.copy(warehouse = source, confirmed = false)
                }
                is FoodSetupSelection.RouteStation -> {
                    val source = (detail as? LocalFoodConfigurationDetail.Station)?.source ?: throw FoodSetupReadFailure(LocalServiceProblem.INVALID_INPUT)
                    if (!source.active) throw FoodSetupReadFailure(LocalServiceProblem.INVALID_INPUT)
                    if (owns()) routeEditor = routeEditor?.let { it.copy(targets = it.targets + (selection.routeKey to source), confirmed = false) }
                }
                FoodSetupSelection.EditStation -> {
                    val source = (detail as? LocalFoodConfigurationDetail.Station)?.source ?: throw FoodSetupReadFailure(LocalServiceProblem.INVALID_INPUT)
                    if (!source.active) throw FoodSetupReadFailure(LocalServiceProblem.INVALID_INPUT)
                    if (owns()) stationEditor = FoodStationEditor(stationId = source.id, expectedStorageRevision = source.storageRevision,
                        english = source.names.english, arabic = source.names.arabic, mode = source.mode)
                }
                FoodSetupSelection.EditRoute -> {
                    val source = (detail as? LocalFoodConfigurationDetail.Route)?.source ?: throw FoodSetupReadFailure(LocalServiceProblem.INVALID_INPUT)
                    val recipe = (selectedDetail(LocalFoodConfigurationSourceKind.RECIPE, source.recipeId) as? LocalFoodConfigurationDetail.Recipe)?.source
                        ?: throw FoodSetupReadFailure(LocalServiceProblem.INVALID_INPUT)
                    val warehouse = (selectedDetail(LocalFoodConfigurationSourceKind.WAREHOUSE, source.warehouseId) as? LocalFoodConfigurationDetail.Warehouse)?.source
                        ?: throw FoodSetupReadFailure(LocalServiceProblem.INVALID_INPUT)
                    if (!recipe.active || !warehouse.active || recipe.routeKeys.size !in 1..8) throw FoodSetupReadFailure(LocalServiceProblem.NOT_IMPLEMENTED)
                    val targets = mutableMapOf<DomainId, LocalFoodStationSource>()
                    for ((routeKey, stationId) in source.targets) {
                        val station = (selectedDetail(LocalFoodConfigurationSourceKind.STATION, stationId) as? LocalFoodConfigurationDetail.Station)?.source
                            ?: throw FoodSetupReadFailure(LocalServiceProblem.INVALID_INPUT)
                        if (!station.active) throw FoodSetupReadFailure(LocalServiceProblem.INVALID_INPUT)
                        if (routeKey in recipe.routeKeys) targets[routeKey] = station
                    }
                    if (owns()) routeEditor = FoodRouteEditor(routeId = source.id, expectedStorageRevision = source.storageRevision,
                        recipe = recipe, warehouse = warehouse, activity = source.activity, channel = source.channel, targets = targets.toMap())
                }
            }
            if (owns()) { picker = null; notice = null; uncertainOperationId = null }
        }
    }
    suspend fun finishStagedDirect(result: LocalStageResult, station: Boolean? = null, markStaged: () -> Unit = {}) {
        val active = owns()
        when (result) {
            is LocalStageResult.Staged -> {
                val submitted = session.workflows.submit(result.operation.operationId)
                currentCoroutineContext().ensureActive()
                val liveDone = submitted is LocalOperationResult.Recorded &&
                    session.workflows.acknowledgeRecorded(submitted.operationId) is LocalAcknowledgementResult.Acknowledged &&
                    submitted.decision == LocalRecordedDecision.APPLIED
                runtime.notifyPendingChanged()
                if (station == true) stationEditor = null else if (station == false) routeEditor = null else {
                    activationHeld = false
                    completed = null
                }
                if (owns()) picker = null
                uncertainOperationId = null
                notice = if (liveDone) {
                    posLocalText(Res.string.pos_w12_b3_food_saved_live_en, Res.string.pos_w12_b3_food_saved_live_ar)
                } else {
                    posLocalText(Res.string.pos_w12_b3_activation_pending_notice_en, Res.string.pos_w12_b3_activation_pending_notice_ar)
                }
                if (owns()) {
                    stagedNeedsPending = !liveDone
                    syncGuard()
                    pendingRefreshRequested = true
                }
                markStaged()
            }
            is LocalStageResult.NotStaged -> {
                if (station == true) stationEditor = stationEditor?.copy(frozen = false, confirmed = false)
                else if (station == false) routeEditor = routeEditor?.copy(frozen = false, confirmed = false)
                else activationHeld = false
                if (active) unavailable(result.problem)
            }
            is LocalStageResult.Uncertain -> {
                runtime.notifyPendingChanged()
                uncertainOperationId = result.operationId
                notice = posLocalText(Res.string.pos_w18_cp_staging_uncertain_en, Res.string.pos_w18_cp_staging_uncertain_ar)
                if (active) {
                    stagedNeedsPending = true
                    unavailable(LocalServiceProblem.STORAGE_UNCERTAIN)
                    pendingRefreshRequested = true
                }
                markStaged()
            }
        }
    }
    fun staged(result: LocalStageResult, station: Boolean? = null, markStaged: () -> Unit = {}) {
        val active = owns()
        when (result) {
            is LocalStageResult.Staged -> {
                runtime.notifyPendingChanged()
                if (station == true) stationEditor = null else if (station == false) routeEditor = null else activationHeld = false
                if (active) picker = null
                uncertainOperationId = null
                notice = posLocalText(Res.string.pos_food_the_original_request_is_retained_not_en, Res.string.pos_food_the_original_request_is_retained_not_ar)
                if (active) { stagedNeedsPending = true; syncGuard(); pendingRefreshRequested = true }
                markStaged()
            }
            is LocalStageResult.NotStaged -> {
                if (station == true) stationEditor = stationEditor?.copy(frozen = false, confirmed = false)
                else if (station == false) routeEditor = routeEditor?.copy(frozen = false, confirmed = false)
                else activationHeld = false
                if (active) unavailable(result.problem)
            }
            is LocalStageResult.Uncertain -> {
                runtime.notifyPendingChanged()
                uncertainOperationId = result.operationId
                notice = posLocalText(Res.string.pos_w18_cp_staging_uncertain_en, Res.string.pos_w18_cp_staging_uncertain_ar)
                if (active) {
                    stagedNeedsPending = true
                    unavailable(LocalServiceProblem.STORAGE_UNCERTAIN)
                    pendingRefreshRequested = true
                }
                markStaged()
            }
        }
    }

    fun retirePresentation() {
        alive = false; generation++
        val retiringWork = work; work = null
        headSecret = ""; headLogin = ""; exactApproved = false
        review = null; completed = null; status = null; picker = null; pendingRefreshRequested = false
        localWorking = false
        effectiveWorkHost.cancel(cardWorkKey)
        retiringWork?.cancel()
    }
    fun detachPresentationOnScroll() {
        alive = false; generation++
        headSecret = ""; headLogin = ""; exactApproved = false
        review = null; completed = null; status = null; picker = null; pendingRefreshRequested = false
        localWorking = false
    }
    DisposableEffect(session, token.entryId, attachmentKey, presentationIdentity) {
        alive = true
        val release = drafts.lifetime.attach(presentationIdentity, ::retirePresentation)
        syncGuard()
        onDispose {
            val wasCurrent = owns()
            release()
            if (workHost != null) {
                detachPresentationOnScroll()
                if (wasCurrent) latestGuard(drafts.hasDraft, effectiveWorkHost.isWorkingNow(cardWorkKey))
            } else {
                retirePresentation()
                if (wasCurrent) latestGuard(drafts.hasDraft, false)
            }
        }
    }
    val statusPhase = effectiveWorkHost.LoadPublicationStatus(
        runtime, token, presentationIdentity, cardWorkKey, parentReady, drafts.lifetime.accessDenied,
        initialStatusRequested, status != null, working,
    ) { readStatus() }
    val loadingStatus = statusPhase == PublicationStatusState.Idle || statusPhase == PublicationStatusState.Loading

    val ready = parentReady && !working && owns()
    val canCreate = mayCreate()
    val retainedCount = status?.references?.size ?: 0
    val recipesLabel = if (retainedCount > 0) {
        posText(
            Res.string.pos_w18_cp_food_view_recipes_count_en,
            Res.string.pos_w18_cp_food_view_recipes_count_ar,
            language.digits(retainedCount.toString()),
        )
    } else {
        posText(Res.string.pos_w12_b3_food_tab_recipes_en, Res.string.pos_w12_b3_food_tab_recipes_ar)
    }

    PosCard {
        Wave17IconHeader(
            glyph = Glyph.ORDER,
            title = posText(Res.string.pos_food_local_restaurant_caf_configuration_en, Res.string.pos_food_local_restaurant_caf_configuration_ar),
            subtitle = posText(Res.string.pos_food_finite_template_one_complete_recipe_en, Res.string.pos_food_finite_template_one_complete_recipe_ar),
        )
        PosFixedProgressSlot(visible = working || loadingStatus)
        if (working) {
            Text(posText(Res.string.pos_food_waiting_for_the_original_native_read_en, Res.string.pos_food_waiting_for_the_original_native_read_ar),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        problem?.let { Notice(localProblem(it), caution = true, screen = "catalog.food_config", code = "POS-FOD-008") }
        nativeProblem?.let {
            com.ukkera.pos.diagnostics.PosDiag.warn("catalog.food_config", "native_problem", fields = mapOf("reason" to it.name))
            Notice(
                posResolvedText(
                    language,
                    Res.string.pos_food_native_result_continue_only_the_exac_en,
                    Res.string.pos_food_native_result_continue_only_the_exac_ar,
                    posResolvedText(
                        language,
                        com.ukkera.pos.app.resources.Res.string.pos_w18_native_device_error_en,
                        com.ukkera.pos.app.resources.Res.string.pos_w18_native_device_error_ar,
                    ),
                ),
                caution = true,
                code = "POS-FOD-007",
                screen = "catalog.food_config",
            )
        }
        notice?.let { noticeText ->
            val pendingOp = uncertainOperationId
            if (pendingOp != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Notice(language.text(noticeText), info = true, screen = "catalog.food_config", modifier = Modifier.weight(1f))
                    Wave18InfoDetailsButton(
                        title = posText(Res.string.pos_w18_cp_uncertain_details_title_en, Res.string.pos_w18_cp_uncertain_details_title_ar),
                        entries = listOf(
                            PosTechnicalDetailEntry(
                                posText(Res.string.pos_w18_cp_action_ref_label_en, Res.string.pos_w18_cp_action_ref_label_ar),
                                pendingOp.value,
                            ),
                        ),
                    )
                }
            } else {
                Notice(language.text(noticeText), info = true, screen = "catalog.food_config")
            }
        }
        if (stagedNeedsPending) {
            PosPrimaryButton(
                text = posText(Res.string.pos_w12_b3_open_pending_actions_en, Res.string.pos_w12_b3_open_pending_actions_ar),
                glyph = Glyph.PENDING,
                onClick = { runtime.openPendingDrawer() },
                enabled = !working,
            )
        }

        // Single clean top-level view switcher (no nested PosTabBar inside card).
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PosChip(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                label = recipesLabel,
            )
            PosChip(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                label = posText(Res.string.pos_w12_b3_food_tab_stations_en, Res.string.pos_w12_b3_food_tab_stations_ar),
            )
            PosChip(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                label = posText(Res.string.pos_w12_b3_food_tab_routing_en, Res.string.pos_w12_b3_food_tab_routing_ar),
            )
        }

        when (selectedTab) {
            0 -> {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosPrimaryButton(
                        text = posText(Res.string.pos_food_new_recipe_proposal_en, Res.string.pos_food_new_recipe_proposal_ar),
                        glyph = Glyph.PLUS,
                        onClick = { if (mayCreate()) { recipeEditor = FoodRecipeEditor(); completed = null; stagedNeedsPending = false; syncGuard() } },
                        enabled = canCreate,
                    )
                    PosSecondaryButton(
                        text = posText(Res.string.pos_food_read_original_recipe_publications_en, Res.string.pos_food_read_original_recipe_publications_ar),
                        glyph = Glyph.REFRESH,
                        onClick = { readStatus() },
                        enabled = ready,
                    )
                }

                recipeEditor?.let { editor ->
                    FoodRecipeTemplate(
                        value = editor,
                        companyId = session.display.companyId,
                        enabled = ready && !editor.frozen,
                        edit = { if (editorReady() && recipeEditor?.publicationId == editor.publicationId && recipeEditor?.frozen == false) recipeEditor = it },
                        output = { readPicker(FoodSetupSelection.Output) },
                        pricingSku = { choiceId -> readPicker(FoodSetupSelection.ChoicePricingSku(choiceId)) },
                        ingredient = { choiceId, componentId -> readPicker(FoodSetupSelection.Ingredient(choiceId, componentId)) },
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosPrimaryButton(
                            text = if (editor.frozen) posResolvedText(language, Res.string.pos_food_retry_retaining_exact_original_propo_en, Res.string.pos_food_retry_retaining_exact_original_propo_ar) else posResolvedText(language, Res.string.pos_food_retain_exact_proposal_and_review_not_en, Res.string.pos_food_retain_exact_proposal_and_review_not_ar),
                            glyph = Glyph.CHECK,
                            onClick = {
                                if (!editorReady()) return@PosPrimaryButton
                                val exact = try { editor.toDraft() } catch (_: Exception) { unavailable(LocalServiceProblem.INVALID_INPUT); return@PosPrimaryButton }
                                recipeEditor = editor.copy(frozen = true)
                                runAction { val result = gateway.prepare(exact); currentCoroutineContext().ensureActive(); if (owns()) adopt(result) }
                            },
                            enabled = ready && editor.complete && mayStartNew,
                        )
                        if (!editor.frozen) PosSecondaryButton(
                            text = posResolvedText(language, Res.string.pos_food_dismiss_unsigned_editor_en, Res.string.pos_food_dismiss_unsigned_editor_ar),
                            onClick = { if (callbackCurrent() && ready) { recipeEditor = null; picker = null; syncGuard() } },
                            enabled = ready,
                        )
                    }
                    if (editor.frozen) Notice(posResolvedText(language, Res.string.pos_food_this_original_recipe_draft_is_frozen_en, Res.string.pos_food_this_original_recipe_draft_is_frozen_ar), info = true, screen = "catalog.food_config")
                }

                if (review == null && completed == null) retainedActionId?.let { original ->
                    HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            posText(Res.string.pos_w18_cp_retained_action_title_en, Res.string.pos_w18_cp_retained_action_title_ar),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        Wave18InfoDetailsButton(
                            title = posText(Res.string.pos_w17_cp_tech_signing_title_en, Res.string.pos_w17_cp_tech_signing_title_ar),
                            entries = listOf(
                                PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_food_original_publication_retained_across_en, Res.string.pos_food_original_publication_retained_across_ar), original.value),
                            ),
                        )
                    }
                    PosSecondaryButton(
                        text = posResolvedText(language, Res.string.pos_admin_read_same_original_publication_befor_en, Res.string.pos_admin_read_same_original_publication_befor_ar),
                        onClick = {
                            runAction {
                                val result = gateway.review(original)
                                currentCoroutineContext().ensureActive()
                                if (owns()) adopt(result)
                            }
                        },
                        enabled = ready,
                    )
                }

                review?.let { exact ->
                    HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
                    Wave17IconHeader(
                        glyph = Glyph.SHIELD,
                        title = posText(Res.string.pos_w17_cp_owner_confirm_title_en, Res.string.pos_w17_cp_owner_confirm_title_ar),
                        subtitle = posResolvedText(language, Res.string.pos_food_company_separate_head_en, Res.string.pos_food_company_separate_head_ar, exact.displayAction.companyName, exact.displayAction.headName, exact.displayAction.headLogin),
                        trailing = {
                            Wave18InfoDetailsButton(
                                title = posText(Res.string.pos_w17_cp_tech_signing_title_en, Res.string.pos_w17_cp_tech_signing_title_ar),
                                subtitle = posText(Res.string.pos_w17_cp_tech_signing_sub_en, Res.string.pos_w17_cp_tech_signing_sub_ar),
                                entries = listOf(
                                    PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_admin_original_native_action_cb1175_en, Res.string.pos_admin_original_native_action_cb1175_ar), exact.displayAction.originalActionId.value),
                                    PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_food_company_organization_en, Res.string.pos_food_company_organization_ar), "${exact.displayAction.proposal.company.companyId.value} / ${exact.displayAction.proposal.company.organizationId.value}"),
                                    PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_food_endorsed_signing_key_en, Res.string.pos_food_endorsed_signing_key_ar), exact.displayAction.signingKeyId.value),
                                    PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_food_original_root_fingerprint_en, Res.string.pos_food_original_root_fingerprint_ar), exact.displayAction.rootFingerprint),
                                    PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_food_exact_content_sha_256_en, Res.string.pos_food_exact_content_sha_256_ar), exact.displayAction.proposal.contentDigest.value),
                                ),
                            )
                        },
                    )
                    FoodRecipePreview(exact.preview)
                    Wave17ResponsivePair(
                        first = {
                            FoodSetupField(posResolvedText(language, Res.string.pos_food_separate_company_head_login_en, Res.string.pos_food_separate_company_head_login_ar), headLogin, 128, ready) { if (editorReady()) headLogin = it }
                        },
                        second = {
                            PosPasswordField(
                                value = headSecret,
                                onValueChange = { if (editorReady() && it.length <= 256) headSecret = it },
                                label = posText(Res.string.pos_food_company_head_password_not_employee_p_en, Res.string.pos_food_company_head_password_not_employee_p_ar),
                                enabled = ready,
                            )
                        },
                    )
                    FoodSetupCheck(posResolvedText(language, Res.string.pos_food_i_approve_the_exact_recipe_ingredien_en, Res.string.pos_food_i_approve_the_exact_recipe_ingredien_ar), exactApproved, ready) { if (editorReady()) exactApproved = it }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosPrimaryButton(
                            text = posResolvedText(language, Res.string.pos_food_authenticate_head_and_sign_exact_rec_en, Res.string.pos_food_authenticate_head_and_sign_exact_rec_ar),
                            glyph = Glyph.SHIELD,
                            onClick = {
                                val password = headSecret.toCharArray(); val login = headLogin; headSecret = ""; exactApproved = false
                                if (!runAction(secret = password) {
                                    try { val result = gateway.approve(exact, login, password); currentCoroutineContext().ensureActive(); if (owns()) adopt(result) }
                                    finally { password.fill('\u0000') }
                                }) password.fill('\u0000')
                            },
                            enabled = ready && exactApproved && headLogin.isNotBlank() && headSecret.length in 4..256,
                        )
                        PosSecondaryButton(
                            text = posResolvedText(language, Res.string.pos_food_read_original_exact_review_en, Res.string.pos_food_read_original_exact_review_ar),
                            onClick = {
                                headSecret = ""; exactApproved = false
                                runAction { val result = gateway.review(exact.displayAction.originalActionId); currentCoroutineContext().ensureActive(); if (owns()) adopt(result) }
                            },
                            enabled = ready,
                        )
                        PosSecondaryButton(
                            text = posResolvedText(language, Res.string.pos_food_close_review_preserve_original_nativ_en, Res.string.pos_food_close_review_preserve_original_nativ_ar),
                            onClick = {
                                if (callbackCurrent() && ready) {
                                    headSecret = ""; headLogin = ""; exactApproved = false; review = null; syncGuard()
                                }
                            },
                            enabled = ready,
                        )
                    }
                }
                completed?.let { signed ->
                    SectionHeading(posResolvedText(language, Res.string.pos_food_head_signed_separate_branch_activati_en, Res.string.pos_food_head_signed_separate_branch_activati_ar))
                    FoodRecipePreview(signed.preview)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosPrimaryButton(
                            text = posText(Res.string.pos_w12_b3_activate_now_en, Res.string.pos_w12_b3_activate_now_ar),
                            glyph = Glyph.CHECK,
                            onClick = {
                                if (!editorReady()) return@PosPrimaryButton
                                activationHeld = true
                                runAction { markStaged -> val result = gateway.stageActivation(signed.originalActionId); currentCoroutineContext().ensureActive(); if (entryOwns()) finishStagedDirect(result, markStaged = markStaged) }
                            },
                            enabled = ready && recipeEditor == null && stationEditor == null && routeEditor == null && picker == null,
                        )
                        PosSecondaryButton(
                            text = posResolvedText(language, Res.string.pos_food_stage_same_exact_recipe_activation_n_en, Res.string.pos_food_stage_same_exact_recipe_activation_n_ar),
                            onClick = {
                                if (!editorReady()) return@PosSecondaryButton
                                activationHeld = true
                                runAction { markStaged -> val result = gateway.stageActivation(signed.originalActionId); currentCoroutineContext().ensureActive(); if (entryOwns()) staged(result, markStaged = markStaged) }
                            },
                            enabled = ready && recipeEditor == null && stationEditor == null && routeEditor == null && picker == null,
                        )
                    }
                    if (activationHeld) Notice(posResolvedText(language, Res.string.pos_food_original_activation_may_be_retained_en, Res.string.pos_food_original_activation_may_be_retained_ar), caution = true, code = "POS-FOD-006", screen = "food.configuration.card")
                }
                status?.let { retained ->
                    Text(posResolvedText(language, Res.string.pos_food_native_recipe_publications_master_ob_en, Res.string.pos_food_native_recipe_publications_master_ob_ar, retained.references.size, formatDisplayDateTime(retained.observedAt.canonicalString(), language)), style = MaterialTheme.typography.bodySmall, color = Muted)
                    retained.references.drop(retainedPage * 8).take(8).forEachIndexed { idx, reference ->
                        val phaseLabel = language.text(reference.phase.authoringLabel())
                        val recipeLabel = posResolvedText(
                            language,
                            Res.string.pos_w18_cp_recipe_item_en,
                            Res.string.pos_w18_cp_recipe_item_ar,
                            language.digits((retainedPage * 8 + idx + 1).toString()),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(recipeLabel, style = MaterialTheme.typography.titleSmall)
                                StatusPill(phaseLabel, caution = reference.phase == CompanyBusinessPublicationPhase.SIGNING_INTENT, info = reference.phase != CompanyBusinessPublicationPhase.SIGNING_INTENT)
                            }
                            Wave18InfoDetailsButton(
                                title = recipeLabel,
                                entries = listOf(
                                    PosTechnicalDetailEntry(posText(Res.string.pos_w18_cp_publication_ref_label_en, Res.string.pos_w18_cp_publication_ref_label_ar), reference.publicationId.value),
                                    PosTechnicalDetailEntry(posText(Res.string.pos_w18_cp_action_ref_label_en, Res.string.pos_w18_cp_action_ref_label_ar), reference.originalActionId.value),
                                ),
                            )
                            if (reference.phase != CompanyBusinessPublicationPhase.SIGNING_INTENT) {
                                PosSecondaryButton(
                                    text = posResolvedText(language, Res.string.pos_admin_open_en, Res.string.pos_admin_open_ar),
                                    onClick = {
                                        if (activationHeld && completed?.originalActionId != reference.originalActionId) return@PosSecondaryButton
                                        runAction { val result = gateway.review(reference.originalActionId); currentCoroutineContext().ensureActive(); if (owns()) adopt(result) }
                                    },
                                    enabled = ready && (!activationHeld || completed?.originalActionId == reference.originalActionId) &&
                                        stationEditor == null && routeEditor == null && picker == null &&
                                        (recipeEditor == null || recipeEditor?.frozen == true && recipeEditor?.publicationId == reference.publicationId),
                                )
                            }
                        }
                        if (reference.phase == CompanyBusinessPublicationPhase.SIGNING_INTENT) {
                            Notice(posResolvedText(language, Res.string.pos_food_held_signing_intent_a_key_signature_en, Res.string.pos_food_held_signing_intent_a_key_signature_ar), caution = true, code = "POS-FOD-005", screen = "food.configuration.card")
                        }
                    }
                    if (retained.references.size > 8) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosSecondaryButton(text = posResolvedText(language, Res.string.pos_food_previous_retained_page_en, Res.string.pos_food_previous_retained_page_ar), onClick = { if (callbackCurrent() && ready) retainedPage-- }, enabled = ready && retainedPage > 0)
                        PosSecondaryButton(text = posResolvedText(language, Res.string.pos_food_next_retained_page_en, Res.string.pos_food_next_retained_page_ar), onClick = { if (callbackCurrent() && ready) retainedPage++ }, enabled = ready && (retainedPage + 1) * 8 < retained.references.size)
                    }
                }
            }

            1 -> {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosPrimaryButton(
                        text = posText(Res.string.pos_food_new_kitchen_station_en, Res.string.pos_food_new_kitchen_station_ar),
                        glyph = Glyph.PLUS,
                        onClick = { if (mayCreate()) { stationEditor = FoodStationEditor(); stagedNeedsPending = false; syncGuard() } },
                        enabled = canCreate,
                    )
                    PosSecondaryButton(
                        text = posText(Res.string.pos_food_read_rename_existing_station_en, Res.string.pos_food_read_rename_existing_station_ar),
                        glyph = Glyph.EDIT,
                        onClick = { readPicker(FoodSetupSelection.EditStation) },
                        enabled = canCreate,
                    )
                }
                stationEditor?.let { editor ->
                    if (editor.hidden) PosSecondaryButton(
                        text = posResolvedText(language, Res.string.pos_food_restore_same_original_station_draft_en, Res.string.pos_food_restore_same_original_station_draft_ar),
                        onClick = { if (callbackCurrent() && ready) { stationEditor = editor.copy(hidden = false); syncGuard() } },
                        enabled = ready,
                    ) else {
                        FoodStationTemplate(editor, ready && !editor.frozen) { if (editorReady() && stationEditor?.operationId == editor.operationId && stationEditor?.frozen == false) stationEditor = it }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PosPrimaryButton(
                                text = if (editor.frozen) posResolvedText(language, Res.string.pos_food_retry_same_station_retention_en, Res.string.pos_food_retry_same_station_retention_ar) else posText(Res.string.pos_w12_b3_station_save_apply_en, Res.string.pos_w12_b3_station_save_apply_ar),
                                glyph = Glyph.CHECK,
                                onClick = {
                                    if (!editorReady()) return@PosPrimaryButton
                                    val exact = try { editor.toDraft() } catch (_: Exception) { unavailable(LocalServiceProblem.INVALID_INPUT); return@PosPrimaryButton }
                                    stationEditor = editor.copy(frozen = true)
                                    runAction { markStaged -> val result = gateway.stageStation(exact); currentCoroutineContext().ensureActive(); if (entryOwns()) finishStagedDirect(result, true, markStaged) }
                                },
                                enabled = ready && editor.complete,
                            )
                            PosSecondaryButton(
                                text = if (editor.frozen) posResolvedText(language, Res.string.pos_food_hide_frozen_editor_recover_original_en, Res.string.pos_food_hide_frozen_editor_recover_original_ar) else posResolvedText(language, Res.string.pos_food_dismiss_station_editor_en, Res.string.pos_food_dismiss_station_editor_ar),
                                onClick = {
                                    if (callbackCurrent() && ready) {
                                        if (editor.frozen) stationEditor = editor.copy(hidden = true) else stationEditor = null
                                        picker = null; syncGuard()
                                    }
                                },
                                enabled = ready,
                            )
                        }
                    }
                }
            }

            else -> {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosPrimaryButton(
                        text = posText(Res.string.pos_food_new_complete_recipe_route_en, Res.string.pos_food_new_complete_recipe_route_ar),
                        glyph = Glyph.PLUS,
                        onClick = { if (mayCreate()) { routeEditor = FoodRouteEditor(); stagedNeedsPending = false; syncGuard() } },
                        enabled = canCreate,
                    )
                    PosSecondaryButton(
                        text = posText(Res.string.pos_food_read_update_existing_route_en, Res.string.pos_food_read_update_existing_route_ar),
                        glyph = Glyph.EDIT,
                        onClick = { readPicker(FoodSetupSelection.EditRoute) },
                        enabled = canCreate,
                    )
                }
                routeEditor?.let { editor ->
                    if (editor.hidden) PosSecondaryButton(
                        text = posResolvedText(language, Res.string.pos_food_restore_same_original_route_draft_en, Res.string.pos_food_restore_same_original_route_draft_ar),
                        onClick = { if (callbackCurrent() && ready) { routeEditor = editor.copy(hidden = false); syncGuard() } },
                        enabled = ready,
                    ) else {
                        FoodRouteTemplate(
                            value = editor,
                            enabled = ready && !editor.frozen,
                            edit = { if (editorReady() && routeEditor?.operationId == editor.operationId && routeEditor?.frozen == false) routeEditor = it },
                            recipe = { readPicker(FoodSetupSelection.RouteRecipe) },
                            warehouse = { readPicker(FoodSetupSelection.Warehouse) },
                            station = { readPicker(FoodSetupSelection.RouteStation(it)) },
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PosPrimaryButton(
                                text = if (editor.frozen) posResolvedText(language, Res.string.pos_food_retry_same_complete_route_retention_en, Res.string.pos_food_retry_same_complete_route_retention_ar) else posText(Res.string.pos_w12_b3_route_save_apply_en, Res.string.pos_w12_b3_route_save_apply_ar),
                                glyph = Glyph.CHECK,
                                onClick = {
                                    if (!editorReady()) return@PosPrimaryButton
                                    val exact = try { editor.toDraft() } catch (_: Exception) { unavailable(LocalServiceProblem.INVALID_INPUT); return@PosPrimaryButton }
                                    routeEditor = editor.copy(frozen = true)
                                    runAction { markStaged -> val result = gateway.stageRoute(exact); currentCoroutineContext().ensureActive(); if (entryOwns()) finishStagedDirect(result, false, markStaged) }
                                },
                                enabled = ready && editor.complete,
                            )
                            PosSecondaryButton(
                                text = if (editor.frozen) posResolvedText(language, Res.string.pos_food_hide_frozen_editor_recover_original_en, Res.string.pos_food_hide_frozen_editor_recover_original_ar) else posResolvedText(language, Res.string.pos_food_dismiss_route_editor_en, Res.string.pos_food_dismiss_route_editor_ar),
                                onClick = {
                                    if (callbackCurrent() && ready) {
                                        if (editor.frozen) routeEditor = editor.copy(hidden = true) else routeEditor = null
                                        picker = null; syncGuard()
                                    }
                                },
                                enabled = ready,
                            )
                        }
                    }
                }
            }
        }
    }

    picker?.let { selected ->
        val sheetTitle = when (selected.selection.kind) {
            LocalFoodConfigurationSourceKind.SKU -> posText(Res.string.pos_w12_b3_picker_sku_en, Res.string.pos_w12_b3_picker_sku_ar)
            LocalFoodConfigurationSourceKind.RECIPE -> posText(Res.string.pos_w12_b3_picker_recipe_en, Res.string.pos_w12_b3_picker_recipe_ar)
            LocalFoodConfigurationSourceKind.STATION -> posText(Res.string.pos_w12_b3_picker_station_en, Res.string.pos_w12_b3_picker_station_ar)
            LocalFoodConfigurationSourceKind.WAREHOUSE -> posText(Res.string.pos_w12_b3_picker_warehouse_en, Res.string.pos_w12_b3_picker_warehouse_ar)
            LocalFoodConfigurationSourceKind.ROUTE -> posText(Res.string.pos_w12_b3_picker_route_en, Res.string.pos_w12_b3_picker_route_ar)
        }
        val activeBadge = posText(Res.string.pos_w12_b3_picker_active_badge_en, Res.string.pos_w12_b3_picker_active_badge_ar)
        val inactiveBadge = posText(Res.string.pos_w12_b3_picker_inactive_badge_en, Res.string.pos_w12_b3_picker_inactive_badge_ar)
        val options = selected.page.labels.map { row ->
            PosPickerOption(
                id = row.id.value,
                value = row,
                title = language.text(row.names),
                badge = if (row.active) activeBadge else inactiveBadge,
                enabled = ready && row.active,
            )
        }
        PosSearchablePickerSheet(
            visible = true,
            title = sheetTitle,
            options = options,
            selectedIds = emptySet(),
            onOptionClick = { opt -> choose(selected.selection, opt.value) },
            onDismissRequest = { if (callbackCurrent() && ready) { picker = null; syncGuard() } },
            loading = working,
            hasMore = selected.page.nextAfter != null,
            loadingMore = working,
            onLoadMore = { selected.page.nextAfter?.let { next -> readPicker(selected.selection, next, append = true) } },
            emptyTitle = posResolvedText(language, Res.string.pos_food_no_sources_in_this_page_configure_an_en, Res.string.pos_food_no_sources_in_this_page_configure_an_ar),
        )
    }
}

internal data class FoodIngredientEditor(val id: DomainId = DomainId.random(), val sku: LocalFoodSkuSource? = null, val quantity: String = "")
internal data class FoodRecipeChoiceEditor(
    val choiceId: DomainId = DomainId.random(),
    val english: String = "",
    val arabic: String = "",
    val modifierIdsText: String = "",
    val pricingSku: LocalFoodSkuSource? = null,
    val ingredients: List<FoodIngredientEditor> = listOf(FoodIngredientEditor()),
    val routeKeys: List<DomainId> = listOf(DomainId.random()),
) {
    fun parsedModifierIds(): List<DomainId>? {
        val trimmed = modifierIdsText.trim()
        if (trimmed.isEmpty()) return emptyList()
        val tokens = trimmed.split(',', ' ', '\n', '\t').map { it.trim() }.filter { it.isNotEmpty() }
        if (tokens.size > 16) return null
        val ids = try { tokens.map(::DomainId) } catch (_: IllegalArgumentException) { return null }
        return if (ids.distinct().size == ids.size) ids else null
    }
}
internal data class FoodRecipeEditor(
    val publicationId: DomainId = DomainId.random(),
    val recipeId: DomainId = DomainId.random(),
    val choiceId: DomainId = DomainId.random(),
    val routeKey: DomainId = DomainId.random(),
    val output: LocalFoodSkuSource? = null,
    val english: String = "",
    val arabic: String = "",
    val yield: String = "",
    val portion: String = "",
    val ingredients: List<FoodIngredientEditor> = listOf(FoodIngredientEditor()),
    val frozen: Boolean = false,
    val choices: List<FoodRecipeChoiceEditor> = listOf(
        FoodRecipeChoiceEditor(
            choiceId = choiceId,
            english = english,
            arabic = arabic,
            ingredients = ingredients,
            routeKeys = listOf(routeKey),
        ),
    ),
) {
    val modifierSetsValid: Boolean get() {
        val parsed = choices.map { it.parsedModifierIds() ?: return false }
        return parsed.map { it.toSet() }.distinct().size == parsed.size
    }
    val complete: Boolean get() {
        val out = output ?: return false
        if (!out.foodOutput() || yield.isBlank() || portion.isBlank()) return false
        if (choices.size !in 1..8 || choices.map { it.choiceId }.distinct().size != choices.size) return false
        if (!modifierSetsValid) return false
        val allRouteKeys = choices.flatMap { it.routeKeys }.distinct()
        if (allRouteKeys.size !in 1..8) return false
        return choices.all { choice ->
            val effectivePricing = choice.pricingSku ?: out
            (choice.english.isNotBlank() || choice.arabic.isNotBlank()) &&
                choice.english.length <= 160 && choice.arabic.length <= 160 &&
                effectivePricing.foodPricingFor(out) &&
                choice.routeKeys.size in 1..4 && choice.routeKeys.distinct().size == choice.routeKeys.size &&
                choice.ingredients.size in 1..16 &&
                choice.ingredients.map { it.id }.distinct().size == choice.ingredients.size &&
                choice.ingredients.all { it.sku?.rawIngredient() == true && it.quantity.isNotBlank() }
        }
    }
    fun toDraft(): LocalFoodRecipeDraft {
        require(complete)
        val source = requireNotNull(output)
        val cleanYield = normalizeLocalNumber(yield).trim()
        val cleanPortion = normalizeLocalNumber(portion).trim()
        val y = Quantity.parse(source.baseUnitId, cleanYield, source.quantityScale).requirePositive()
        val p = Quantity.parse(source.baseUnitId, cleanPortion, source.quantityScale).requirePositive()
        val choiceDrafts = choices.map { choice ->
            val modifiers = requireNotNull(choice.parsedModifierIds())
            val effectivePricing = choice.pricingSku ?: source
            val components = choice.ingredients.map { component ->
                val sku = requireNotNull(component.sku)
                val cleanQty = normalizeLocalNumber(component.quantity).trim()
                val q = Quantity.parse(sku.baseUnitId, cleanQty, sku.quantityScale).requirePositive()
                require((q.toFraction() * p.toFraction() / y.toFraction()).toScaledLongExact(q.scale) > 0)
                LocalFoodRecipeIngredientDraft(component.id, sku, cleanQty)
            }
            LocalFoodRecipeChoiceDraft(
                choice.choiceId,
                LocalText(choice.english, choice.arabic),
                modifiers,
                components,
                choice.routeKeys.toList(),
                effectivePricing,
            )
        }
        return LocalFoodRecipeDraft(publicationId, recipeId, source, null, cleanYield, cleanPortion, choiceDrafts)
    }
}
internal data class FoodStationEditor(val operationId: OperationId = OperationId.random(), val stationId: DomainId = DomainId.random(),
    val expectedStorageRevision: Revision? = null, val english: String = "", val arabic: String = "",
    val mode: LocalFoodConfigurationStationMode = LocalFoodConfigurationStationMode.DISPLAY,
    val confirmed: Boolean = false, val frozen: Boolean = false, val hidden: Boolean = false) {
    val complete: Boolean get() = (english.isNotBlank() || arabic.isNotBlank()) && confirmed
    fun toDraft(): LocalFoodStationDraft {
        require(complete && english.length <= 160 && arabic.length <= 160)
        return LocalFoodStationDraft(operationId, stationId, expectedStorageRevision, LocalText(english, arabic), mode)
    }
}
internal data class FoodRouteEditor(val operationId: OperationId = OperationId.random(), val routeId: DomainId = DomainId.random(),
    val expectedStorageRevision: Revision? = null, val recipe: LocalFoodRecipeSource? = null, val warehouse: LocalFoodWarehouseSource? = null,
    val activity: LocalFoodConfigurationActivity = LocalFoodConfigurationActivity.RESTAURANT,
    val channel: LocalFoodConfigurationChannel = LocalFoodConfigurationChannel.COUNTER,
    val targets: Map<DomainId, LocalFoodStationSource> = emptyMap(), val confirmed: Boolean = false,
    val frozen: Boolean = false, val hidden: Boolean = false) {
    val complete: Boolean get() = recipe?.let { selected -> confirmed && selected.active && selected.routeKeys.size in 1..8 && warehouse?.active == true &&
        targets.keys == selected.routeKeys.toSet() && targets.values.all { it.active } } == true
    fun toDraft(): LocalFoodRouteDraft {
        require(complete)
        val selected = requireNotNull(recipe)
        return LocalFoodRouteDraft(operationId, routeId, expectedStorageRevision, selected, activity, channel, requireNotNull(warehouse),
            selected.routeKeys.map { LocalFoodRouteTarget(it, requireNotNull(targets[it])) })
    }
}
private sealed interface FoodSetupSelection {
    val kind: LocalFoodConfigurationSourceKind
    data object Output : FoodSetupSelection { override val kind = LocalFoodConfigurationSourceKind.SKU }
    data class ChoicePricingSku(val choiceId: DomainId) : FoodSetupSelection { override val kind = LocalFoodConfigurationSourceKind.SKU }
    data class Ingredient(val choiceId: DomainId, val componentId: DomainId) : FoodSetupSelection { override val kind = LocalFoodConfigurationSourceKind.SKU }
    data object RouteRecipe : FoodSetupSelection { override val kind = LocalFoodConfigurationSourceKind.RECIPE }
    data object Warehouse : FoodSetupSelection { override val kind = LocalFoodConfigurationSourceKind.WAREHOUSE }
    data class RouteStation(val routeKey: DomainId) : FoodSetupSelection { override val kind = LocalFoodConfigurationSourceKind.STATION }
    data object EditStation : FoodSetupSelection { override val kind = LocalFoodConfigurationSourceKind.STATION }
    data object EditRoute : FoodSetupSelection { override val kind = LocalFoodConfigurationSourceKind.ROUTE }
}
private data class FoodSetupPicker(val selection: FoodSetupSelection, val page: LocalFoodConfigurationSourcePage)
private class FoodSetupReadFailure(val problem: LocalServiceProblem) : Exception()
private fun LocalFoodSkuSource.foodOutput(): Boolean = active && canSell && fulfillment == LocalCompanySkuFulfillment.MADE_TO_ORDER && skuRevision.value > 0
private fun LocalFoodSkuSource.foodPricingFor(output: LocalFoodSkuSource): Boolean =
    foodOutput() && productId == output.productId && baseUnitId == output.baseUnitId && quantityScale == output.quantityScale
private fun LocalFoodSkuSource.rawIngredient(): Boolean = active && canPurchase && fulfillment == LocalCompanySkuFulfillment.RETAIL &&
    tracking in setOf(LocalCompanyStockTracking.QUANTITY, LocalCompanyStockTracking.LOT)
private fun LocalFoodConfigurationDetail.storageRevision(): Revision = when (this) {
    is LocalFoodConfigurationDetail.Sku -> source.storageRevision
    is LocalFoodConfigurationDetail.Recipe -> source.storageRevision
    is LocalFoodConfigurationDetail.Station -> source.storageRevision
    is LocalFoodConfigurationDetail.Warehouse -> source.storageRevision
    is LocalFoodConfigurationDetail.Route -> source.storageRevision
}

private val STANDARD_FOOD_UNIT_CODES = listOf("EA", "KG", "G", "L", "ML", "BOX", "PACK")

private fun resolveFoodSkuUnitLabel(sku: LocalFoodSkuSource, companyId: DomainId, language: AppLanguage): String {
    val matched = STANDARD_FOOD_UNIT_CODES.firstOrNull { code ->
        canonicalStandardUnitId(companyId, code) == sku.baseUnitId
    }
    return when (matched) {
        "EA" -> posResolvedText(language, Res.string.pos_admin_piece_each_en, Res.string.pos_admin_piece_each_ar)
        "KG" -> posResolvedText(language, Res.string.pos_admin_kilogram_kg_en, Res.string.pos_admin_kilogram_kg_ar)
        "G" -> posResolvedText(language, Res.string.pos_w12_b3_unit_gram_en, Res.string.pos_w12_b3_unit_gram_ar)
        "L" -> posResolvedText(language, Res.string.pos_admin_liter_l_en, Res.string.pos_admin_liter_l_ar)
        "ML" -> posResolvedText(language, Res.string.pos_w12_b3_unit_ml_en, Res.string.pos_w12_b3_unit_ml_ar)
        "BOX" -> posResolvedText(language, Res.string.pos_w12_b3_unit_box_en, Res.string.pos_w12_b3_unit_box_ar)
        "PACK" -> posResolvedText(language, Res.string.pos_w12_b3_unit_pack_en, Res.string.pos_w12_b3_unit_pack_ar)
        else -> posResolvedText(
            language,
            Res.string.pos_w12_b3_ingredient_unit_decimals_en,
            Res.string.pos_w12_b3_ingredient_unit_decimals_ar,
            sku.quantityScale,
        )
    }
}

@Composable
private fun stationModeLabel(mode: LocalFoodConfigurationStationMode): String = when (mode) {
    LocalFoodConfigurationStationMode.DISPLAY -> posText(Res.string.pos_w12_b3_station_mode_display_en, Res.string.pos_w12_b3_station_mode_display_ar)
    LocalFoodConfigurationStationMode.PAPER -> posText(Res.string.pos_w12_b3_station_mode_paper_en, Res.string.pos_w12_b3_station_mode_paper_ar)
}

@Composable
private fun foodActivityLabel(activity: LocalFoodConfigurationActivity): String = when (activity) {
    LocalFoodConfigurationActivity.RESTAURANT -> posText(Res.string.pos_w12_b3_activity_restaurant_en, Res.string.pos_w12_b3_activity_restaurant_ar)
    LocalFoodConfigurationActivity.CAFE -> posText(Res.string.pos_w12_b3_activity_cafe_en, Res.string.pos_w12_b3_activity_cafe_ar)
}

@Composable
private fun foodChannelLabel(channel: LocalFoodConfigurationChannel): String = when (channel) {
    LocalFoodConfigurationChannel.DINE_IN -> posText(Res.string.pos_w12_b3_channel_dine_in_en, Res.string.pos_w12_b3_channel_dine_in_ar)
    LocalFoodConfigurationChannel.COUNTER -> posText(Res.string.pos_w12_b3_channel_counter_en, Res.string.pos_w12_b3_channel_counter_ar)
    LocalFoodConfigurationChannel.TAKEAWAY -> posText(Res.string.pos_w12_b3_channel_takeaway_en, Res.string.pos_w12_b3_channel_takeaway_ar)
    LocalFoodConfigurationChannel.DELIVERY -> posText(Res.string.pos_w12_b3_channel_delivery_en, Res.string.pos_w12_b3_channel_delivery_ar)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FoodRecipeTemplate(
    value: FoodRecipeEditor,
    companyId: DomainId,
    enabled: Boolean,
    edit: (FoodRecipeEditor) -> Unit,
    output: () -> Unit,
    pricingSku: (DomainId) -> Unit,
    ingredient: (DomainId, DomainId) -> Unit,
) {
    val language = LocalAppLanguage.current
    fun updateChoice(choiceId: DomainId, transform: (FoodRecipeChoiceEditor) -> FoodRecipeChoiceEditor) {
        val nextChoices = value.choices.map { if (it.choiceId == choiceId) transform(it) else it }
        val first = nextChoices.first()
        edit(value.copy(english = first.english, arabic = first.arabic, ingredients = first.ingredients, choices = nextChoices))
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CardHeading(posText(Res.string.pos_r2_food_recipe_choices_heading_en, Res.string.pos_r2_food_recipe_choices_heading_ar))
        Wave18InfoDetailsButton(
            title = posText(Res.string.pos_w18_cp_food_draft_ref_en, Res.string.pos_w18_cp_food_draft_ref_ar),
            entries = listOf(
                PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_food_stable_native_publication_draft_en, Res.string.pos_food_stable_native_publication_draft_ar), value.publicationId.value),
            ),
        )
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PosSecondaryButton(
            text = posText(Res.string.pos_w17_cp_food_select_dish_en, Res.string.pos_w17_cp_food_select_dish_ar),
            glyph = Glyph.SEARCH,
            onClick = output,
            enabled = enabled,
        )
    }
    value.output?.let { FoodSetupSku(it) }
    Wave17ResponsivePair(
        first = {
            FoodSetupField(posText(Res.string.pos_food_recipe_yield_in_output_base_unit_exa_en, Res.string.pos_food_recipe_yield_in_output_base_unit_exa_ar), value.yield, 64, enabled, true) { edit(value.copy(yield = it)) }
        },
        second = {
            FoodSetupField(posText(Res.string.pos_food_one_portion_in_same_output_base_unit_en, Res.string.pos_food_one_portion_in_same_output_base_unit_ar), value.portion, 64, enabled, true) { edit(value.copy(portion = it)) }
        },
    )
    if (!value.modifierSetsValid) {
        Notice(posText(Res.string.pos_r2_food_duplicate_modifier_set_warning_en, Res.string.pos_r2_food_duplicate_modifier_set_warning_ar), caution = true, code = "POS-FOD-004", screen = "food.configuration.card")
    }
    value.choices.forEachIndexed { index, choice ->
        val num = (index + 1).toString()
        val parsedMods = choice.parsedModifierIds().orEmpty()
        HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    posResolvedText(language, Res.string.pos_r2_food_choice_number_en, Res.string.pos_r2_food_choice_number_ar, num, language.digits(num)),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Wave18InfoDetailsButton(
                    title = posText(Res.string.pos_w18_cp_food_modifiers_ref_en, Res.string.pos_w18_cp_food_modifiers_ref_ar),
                    entries = listOf(
                        PosTechnicalDetailEntry(posText(Res.string.pos_w18_cp_entity_ref_label_en, Res.string.pos_w18_cp_entity_ref_label_ar), choice.choiceId.value),
                    ) + parsedMods.mapIndexed { mIdx, mId ->
                        PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_w12_b3_modifier_option_tag_en, Res.string.pos_w12_b3_modifier_option_tag_ar, mIdx + 1), mId.value)
                    },
                    extraContent = {
                        FoodSetupField(posText(Res.string.pos_r2_food_choice_modifiers_label_en, Res.string.pos_r2_food_choice_modifiers_label_ar), choice.modifierIdsText, 640, enabled) {
                            updateChoice(choice.choiceId) { cur -> cur.copy(modifierIdsText = it) }
                        }
                    },
                )
                if (value.choices.size > 1) {
                    PosSecondaryButton(
                        text = posText(Res.string.pos_w17_cp_food_remove_en, Res.string.pos_w17_cp_food_remove_ar),
                        glyph = Glyph.TRASH,
                        onClick = {
                            val nextChoices = value.choices.filterNot { it.choiceId == choice.choiceId }
                            val first = nextChoices.first()
                            edit(value.copy(english = first.english, arabic = first.arabic, ingredients = first.ingredients, choices = nextChoices))
                        },
                        enabled = enabled,
                    )
                }
            }
            Wave17ResponsivePair(
                first = {
                    FoodSetupField(posText(Res.string.pos_food_choice_name_in_english_en, Res.string.pos_food_choice_name_in_english_ar), choice.english, 160, enabled) {
                        updateChoice(choice.choiceId) { cur -> cur.copy(english = it) }
                    }
                },
                second = {
                    FoodSetupField(posText(Res.string.pos_food_choice_name_in_arabic_en, Res.string.pos_food_choice_name_in_arabic_ar), choice.arabic, 160, enabled) {
                        updateChoice(choice.choiceId) { cur -> cur.copy(arabic = it) }
                    }
                },
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                parsedMods.forEachIndexed { modIndex, modId ->
                    val modLabel = posResolvedText(
                        language,
                        Res.string.pos_w12_b3_modifier_option_tag_en,
                        Res.string.pos_w12_b3_modifier_option_tag_ar,
                        modIndex + 1,
                    )
                    PosChip(
                        selected = true,
                        onClick = {
                            if (enabled) updateChoice(choice.choiceId) { cur ->
                                val next = cur.parsedModifierIds().orEmpty().filterNot { it == modId }
                                cur.copy(modifierIdsText = next.joinToString(",") { it.value })
                            }
                        },
                        enabled = enabled,
                        label = "$modLabel ×",
                    )
                }
                PosSecondaryButton(
                    text = posResolvedText(language, Res.string.pos_r2_food_add_modifier_chip_en, Res.string.pos_r2_food_add_modifier_chip_ar),
                    glyph = Glyph.PLUS,
                    onClick = {
                        updateChoice(choice.choiceId) { cur ->
                            val current = cur.parsedModifierIds() ?: return@updateChoice cur
                            if (current.size >= 16) cur
                            else cur.copy(modifierIdsText = (current + DomainId.random()).joinToString(",") { it.value })
                        }
                    },
                    enabled = enabled && parsedMods.size < 16,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PosSecondaryButton(
                    text = posResolvedText(language, Res.string.pos_r2_food_choice_pricing_sku_en, Res.string.pos_r2_food_choice_pricing_sku_ar),
                    glyph = Glyph.SEARCH,
                    onClick = { pricingSku(choice.choiceId) },
                    enabled = enabled && value.output != null,
                )
                if (choice.pricingSku != null) {
                    PosSecondaryButton(
                        text = posResolvedText(language, Res.string.pos_r2_food_reset_pricing_sku_en, Res.string.pos_r2_food_reset_pricing_sku_ar),
                        onClick = { updateChoice(choice.choiceId) { cur -> cur.copy(pricingSku = null) } },
                        enabled = enabled,
                    )
                }
            }
            (choice.pricingSku ?: value.output)?.let { FoodSetupSku(it) }
            Text(posResolvedText(language, Res.string.pos_r2_food_choice_route_keys_en, Res.string.pos_r2_food_choice_route_keys_ar), style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                choice.routeKeys.forEachIndexed { rkIdx, rk ->
                    val slotLabel = posResolvedText(language, Res.string.pos_w12_b3_route_slot_label_en, Res.string.pos_w12_b3_route_slot_label_ar, rkIdx + 1)
                    PosChip(
                        selected = true,
                        onClick = {
                            if (enabled && choice.routeKeys.size > 1) {
                                updateChoice(choice.choiceId) { cur -> cur.copy(routeKeys = cur.routeKeys.filterNot { it == rk }) }
                            }
                        },
                        enabled = enabled,
                        label = if (choice.routeKeys.size > 1) "$slotLabel ×" else slotLabel,
                    )
                }
                PosSecondaryButton(
                    text = posResolvedText(language, Res.string.pos_r2_food_add_route_key_en, Res.string.pos_r2_food_add_route_key_ar),
                    glyph = Glyph.PLUS,
                    onClick = {
                        updateChoice(choice.choiceId) { cur ->
                            if (cur.routeKeys.size >= 4) cur else cur.copy(routeKeys = cur.routeKeys + DomainId.random())
                        }
                    },
                    enabled = enabled && choice.routeKeys.size < 4 && value.choices.flatMap { it.routeKeys }.distinct().size < 8,
                )
            }
            Text(
                posText(Res.string.pos_w17_cp_food_ingredients_heading_en, Res.string.pos_w17_cp_food_ingredients_heading_ar),
                style = MaterialTheme.typography.titleSmall,
            )
            choice.ingredients.forEachIndexed { ingIdx, component ->
                val unitLabel = component.sku?.let { resolveFoodSkuUnitLabel(it, companyId, language) }
                if (ingIdx > 0) HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
                Wave17ResponsivePair(
                    first = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            PosSecondaryButton(
                                text = posText(Res.string.pos_w17_cp_food_add_ingredient_en, Res.string.pos_w17_cp_food_add_ingredient_ar),
                                glyph = Glyph.SEARCH,
                                onClick = { ingredient(choice.choiceId, component.id) },
                                enabled = enabled,
                            )
                            component.sku?.let { FoodSetupSku(it) }
                        }
                    },
                    second = {
                        val qtyFieldLabel = if (unitLabel != null) {
                            posResolvedText(language, Res.string.pos_w12_b3_ingredient_qty_with_unit_en, Res.string.pos_w12_b3_ingredient_qty_with_unit_ar, unitLabel)
                        } else {
                            posResolvedText(language, Res.string.pos_food_ingredient_quantity_per_complete_rec_en, Res.string.pos_food_ingredient_quantity_per_complete_rec_ar)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = component.quantity,
                                onValueChange = { quantity ->
                                    if (enabled && quantity.length <= 64) {
                                        updateChoice(choice.choiceId) { cur ->
                                            cur.copy(ingredients = cur.ingredients.map { if (it.id == component.id) it.copy(quantity = quantity) else it })
                                        }
                                    }
                                },
                                label = { Text(qtyFieldLabel) },
                                trailingIcon = unitLabel?.let { code ->
                                    {
                                        StatusPill(text = code, info = true, modifier = Modifier.padding(end = 8.dp))
                                    }
                                },
                                enabled = enabled,
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (choice.ingredients.size > 1) {
                                PosSecondaryButton(
                                    text = posText(Res.string.pos_w17_cp_food_remove_en, Res.string.pos_w17_cp_food_remove_ar),
                                    glyph = Glyph.TRASH,
                                    onClick = {
                                        updateChoice(choice.choiceId) { cur -> cur.copy(ingredients = cur.ingredients.filterNot { it.id == component.id }) }
                                    },
                                    enabled = enabled,
                                )
                            }
                        }
                    },
                )
            }
            PosSecondaryButton(
                text = posText(Res.string.pos_food_add_ingredient_up_to_16_en, Res.string.pos_food_add_ingredient_up_to_16_ar),
                glyph = Glyph.PLUS,
                onClick = {
                    updateChoice(choice.choiceId) { cur -> cur.copy(ingredients = cur.ingredients + FoodIngredientEditor()) }
                },
                enabled = enabled && choice.ingredients.size < 16,
            )
        }
    }
    PosSecondaryButton(
        text = posText(Res.string.pos_r2_food_add_choice_en, Res.string.pos_r2_food_add_choice_ar),
        glyph = Glyph.PLUS,
        onClick = {
            if (value.choices.size < 8) {
                val baseRouteKey = value.choices.firstOrNull()?.routeKeys?.firstOrNull() ?: DomainId.random()
                val nextChoice = FoodRecipeChoiceEditor(
                    modifierIdsText = DomainId.random().value,
                    routeKeys = listOf(baseRouteKey),
                )
                edit(value.copy(choices = value.choices + nextChoice))
            }
        },
        enabled = enabled && value.choices.size < 8,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FoodStationTemplate(value: FoodStationEditor, enabled: Boolean, edit: (FoodStationEditor) -> Unit) {
    CardHeading(posText(Res.string.pos_food_kitchen_station_configuration_en, Res.string.pos_food_kitchen_station_configuration_ar))
    Wave17ResponsivePair(
        first = {
            FoodSetupField(posText(Res.string.pos_food_english_name_en, Res.string.pos_food_english_name_ar), value.english, 160, enabled) { edit(value.copy(english = it, confirmed = false)) }
        },
        second = {
            FoodSetupField(posText(Res.string.pos_food_arabic_name_en, Res.string.pos_food_arabic_name_ar), value.arabic, 160, enabled) { edit(value.copy(arabic = it, confirmed = false)) }
        },
    )
    Text(posText(Res.string.pos_w12_b3_food_station_mode_label_en, Res.string.pos_w12_b3_food_station_mode_label_ar), style = MaterialTheme.typography.labelMedium, color = Muted)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LocalFoodConfigurationStationMode.entries.forEach { mode ->
            PosChip(
                selected = value.mode == mode,
                enabled = enabled && value.expectedStorageRevision == null,
                onClick = { edit(value.copy(mode = mode, confirmed = false)) },
                label = stationModeLabel(mode),
            )
        }
    }
    Text(posText(Res.string.pos_food_existing_modes_retirement_require_dr_en, Res.string.pos_food_existing_modes_retirement_require_dr_ar), style = MaterialTheme.typography.bodySmall, color = Muted)
    FoodSetupCheck(posText(Res.string.pos_food_i_confirm_this_station_name_mode_bra_en, Res.string.pos_food_i_confirm_this_station_name_mode_bra_ar), value.confirmed, enabled) { edit(value.copy(confirmed = it)) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FoodRouteTemplate(value: FoodRouteEditor, enabled: Boolean, edit: (FoodRouteEditor) -> Unit,
    recipe: () -> Unit, warehouse: () -> Unit, station: (DomainId) -> Unit) {
    val language = LocalAppLanguage.current
    CardHeading(posText(Res.string.pos_food_complete_recipe_station_warehouse_ro_en, Res.string.pos_food_complete_recipe_station_warehouse_ro_ar))
    Wave17ResponsivePair(
        first = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PosSecondaryButton(
                    text = posText(Res.string.pos_w17_cp_food_select_recipe_en, Res.string.pos_w17_cp_food_select_recipe_ar),
                    glyph = Glyph.SEARCH,
                    onClick = recipe,
                    enabled = enabled && value.expectedStorageRevision == null,
                )
                value.recipe?.let { selected ->
                    StatusPill(text = language.text(selected.names), info = true)
                }
            }
        },
        second = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PosSecondaryButton(
                    text = posText(Res.string.pos_w17_cp_food_select_warehouse_en, Res.string.pos_w17_cp_food_select_warehouse_ar),
                    glyph = Glyph.SEARCH,
                    onClick = warehouse,
                    enabled = enabled,
                )
                value.warehouse?.let { StatusPill(text = language.text(it.names), info = true) }
            }
        },
    )
    Wave17ResponsivePair(
        first = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(posText(Res.string.pos_w12_b3_activity_label_en, Res.string.pos_w12_b3_activity_label_ar), style = MaterialTheme.typography.labelMedium, color = Muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LocalFoodConfigurationActivity.entries.forEach { activity ->
                        PosChip(
                            selected = value.activity == activity,
                            enabled = enabled && value.expectedStorageRevision == null,
                            onClick = { edit(value.copy(activity = activity, confirmed = false)) },
                            label = foodActivityLabel(activity),
                        )
                    }
                }
            }
        },
        second = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(posText(Res.string.pos_w12_b3_channel_label_en, Res.string.pos_w12_b3_channel_label_ar), style = MaterialTheme.typography.labelMedium, color = Muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LocalFoodConfigurationChannel.entries.forEach { channel ->
                        PosChip(
                            selected = value.channel == channel,
                            enabled = enabled && value.expectedStorageRevision == null,
                            onClick = { edit(value.copy(channel = channel, confirmed = false)) },
                            label = foodChannelLabel(channel),
                        )
                    }
                }
            }
        },
    )
    value.recipe?.routeKeys?.forEachIndexed { idx, routeKey ->
        HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(posResolvedText(language, Res.string.pos_w12_b3_route_slot_label_en, Res.string.pos_w12_b3_route_slot_label_ar, idx + 1), style = MaterialTheme.typography.titleSmall)
                value.targets[routeKey]?.let { StatusPill(text = language.text(it.names), info = true) }
            }
            PosSecondaryButton(
                text = posText(Res.string.pos_w17_cp_food_select_station_en, Res.string.pos_w17_cp_food_select_station_ar),
                glyph = Glyph.SEARCH,
                onClick = { station(routeKey) },
                enabled = enabled,
            )
        }
    }
    Notice(posText(Res.string.pos_food_every_route_key_is_required_at_most_en, Res.string.pos_food_every_route_key_is_required_at_most_ar), info = true)
    FoodSetupCheck(posText(Res.string.pos_food_i_confirm_all_selected_recipe_keys_s_en, Res.string.pos_food_i_confirm_all_selected_recipe_keys_s_ar),
        value.confirmed, enabled) { edit(value.copy(confirmed = it)) }
}

@Composable
private fun FoodRecipePreview(value: LocalFoodRecipePreview) {
    val language = LocalAppLanguage.current
    val primaryDishTitle = value.choices.firstOrNull()?.let { language.text(it.names) }.orEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (primaryDishTitle.isNotBlank()) {
                Text(primaryDishTitle, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            }
            StatusPill(
                text = if (value.active) {
                    posText(Res.string.pos_w17_cp_food_active_badge_en, Res.string.pos_w17_cp_food_active_badge_ar)
                } else {
                    posText(Res.string.pos_w17_cp_food_inactive_badge_en, Res.string.pos_w17_cp_food_inactive_badge_ar)
                },
                caution = !value.active,
            )
            Wave18InfoDetailsButton(
                title = posText(Res.string.pos_w17_cp_tech_signing_title_en, Res.string.pos_w17_cp_tech_signing_title_ar),
                subtitle = posText(Res.string.pos_w17_cp_tech_signing_sub_en, Res.string.pos_w17_cp_tech_signing_sub_ar),
                entries = listOf(
                    PosTechnicalDetailEntry(posText(Res.string.pos_food_recipe_genuinely_signed_recipe_revis_en, Res.string.pos_food_recipe_genuinely_signed_recipe_revis_ar), "${value.recipeId.value} / ${value.revision.value}"),
                    PosTechnicalDetailEntry(posText(Res.string.pos_food_output_sku_genuinely_signed_sku_revi_en, Res.string.pos_food_output_sku_genuinely_signed_sku_revi_ar), "${value.outputSkuId.value} / ${value.outputSkuRevision.value}"),
                    PosTechnicalDetailEntry(posText(Res.string.pos_food_output_base_unit_precision_en, Res.string.pos_food_output_base_unit_precision_ar), "${value.portionQuantity.unitId.value} / ${value.portionQuantity.scale}"),
                ),
                extraContent = {
                    value.choices.forEach { choice ->
                        IdentifierText(posResolvedText(language, Res.string.pos_food_complete_choice_pricing_sku_en, Res.string.pos_food_complete_choice_pricing_sku_ar), "${choice.id.value} / ${choice.pricingSkuId.value}")
                        if (choice.modifierIds.isNotEmpty()) {
                            Text(posResolvedText(language, Res.string.pos_food_modifiers_en, Res.string.pos_food_modifiers_ar, choice.modifierIds.joinToString { it.value }, choice.modifierIds.joinToString { it.value }), style = MaterialTheme.typography.bodySmall, color = Muted)
                        }
                        choice.ingredients.forEach { component ->
                            IdentifierText(posResolvedText(language, Res.string.pos_food_ingredient_component_sku_signed_revi_en, Res.string.pos_food_ingredient_component_sku_signed_revi_ar),
                                "${component.componentId.value} / ${component.skuId.value} / ${component.skuRevision.value}")
                            IdentifierText(
                                posResolvedText(language, Res.string.pos_food_exact_ingredient_base_unit_en, Res.string.pos_food_exact_ingredient_base_unit_ar),
                                posResolvedText(language, Res.string.pos_w18_cp_unit_scale_en, Res.string.pos_w18_cp_unit_scale_ar, component.quantityPerYield.unitId.value, language.digits(component.quantityPerYield.scale.toString())),
                            )
                        }
                        choice.routeKeys.forEach { IdentifierText(posResolvedText(language, Res.string.pos_food_exact_company_route_key_en, Res.string.pos_food_exact_company_route_key_ar), it.value) }
                    }
                },
            )
        }
        Wave17SummaryRow(
            label = posText(Res.string.pos_w17_cp_food_yield_label_en, Res.string.pos_w17_cp_food_yield_label_ar),
            value = language.foodQuantity(value.yieldQuantity),
        )
        Wave17SummaryRow(
            label = posText(Res.string.pos_w17_cp_food_portion_label_en, Res.string.pos_w17_cp_food_portion_label_ar),
            value = language.foodQuantity(value.portionQuantity),
        )
        value.choices.forEach { choice ->
            HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(language.text(choice.names), style = MaterialTheme.typography.titleSmall)
                choice.ingredients.forEachIndexed { idx, component ->
                    Wave17SummaryRow(
                        label = posText(
                            Res.string.pos_w17_cp_food_ingredient_line_en,
                            Res.string.pos_w17_cp_food_ingredient_line_ar,
                            idx + 1,
                        ),
                        value = language.foodQuantity(component.quantityPerYield),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FoodSetupSku(value: LocalFoodSkuSource) {
    val language = LocalAppLanguage.current
    val fulfillmentLabel = when (value.fulfillment) {
        LocalCompanySkuFulfillment.RETAIL -> posText(Res.string.pos_w12_b3_food_fulfillment_retail_en, Res.string.pos_w12_b3_food_fulfillment_retail_ar)
        LocalCompanySkuFulfillment.MADE_TO_ORDER -> posText(Res.string.pos_w12_b3_food_fulfillment_mto_en, Res.string.pos_w12_b3_food_fulfillment_mto_ar)
        null -> null
    }
    val trackingLabel = when (value.tracking) {
        LocalCompanyStockTracking.QUANTITY -> posText(Res.string.pos_w12_b3_tracking_qty_en, Res.string.pos_w12_b3_tracking_qty_ar)
        LocalCompanyStockTracking.LOT -> posText(Res.string.pos_w12_b3_tracking_lot_en, Res.string.pos_w12_b3_tracking_lot_ar)
        LocalCompanyStockTracking.SERIAL -> posText(Res.string.pos_w12_b3_tracking_serial_en, Res.string.pos_w12_b3_tracking_serial_ar)
        null -> null
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(language.text(value.names), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Wave18InfoDetailsButton(
                title = posText(Res.string.pos_w18_cp_sku_details_title_en, Res.string.pos_w18_cp_sku_details_title_ar),
                entries = listOf(
                    PosTechnicalDetailEntry(posText(Res.string.pos_food_actual_sku_signed_revision_storage_r_en, Res.string.pos_food_actual_sku_signed_revision_storage_r_ar), "${value.id.value} / ${value.skuRevision.value} / ${value.storageRevision.value}"),
                    PosTechnicalDetailEntry(posText(Res.string.pos_food_exact_base_unit_precision_en, Res.string.pos_food_exact_base_unit_precision_ar), "${value.baseUnitId.value} / ${value.quantityScale}"),
                ),
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            fulfillmentLabel?.let { StatusPill(text = it, info = true) }
            trackingLabel?.let { StatusPill(text = it, info = true) }
        }
    }
}
@Composable
private fun FoodSetupField(title: String, value: String, maximum: Int, enabled: Boolean, decimal: Boolean = false, change: (String) -> Unit) {
    PosTextField(
        value = value,
        label = title,
        onChange = { if (enabled) change(it) },
        keyboard = if (decimal) KeyboardType.Decimal else KeyboardType.Text,
        enabled = enabled,
        maxLength = maximum,
    )
}
@Composable
private fun FoodSetupCheck(label: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    PosCheckboxRow(label = label, checked = checked, onCheckedChange = change, enabled = enabled)
}
