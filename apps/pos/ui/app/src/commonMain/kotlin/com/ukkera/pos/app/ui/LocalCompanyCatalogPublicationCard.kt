package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.catalog.CatalogAttribute
import com.ukkera.pos.catalog.CatalogAttributeValue
import com.ukkera.pos.catalog.VariantAxis
import com.ukkera.pos.catalog.VariantValue
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.ProductUnitConversion
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.security.CompanyBusinessPublicationPhase
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.types.Code
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.ExactDecimal
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UnitConversionRate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlin.text.CharacterCodingException
import com.ukkera.pos.app.resources.*

/** Same-entry data only. Lazy-list disposal or adapter renewal must not lose original IDs. */
internal class LocalCompanyCatalogEntryDrafts {
    val lifetime = LocalConfigurationEntryLifetime()
    val retainedActionId = mutableStateOf<DomainId?>(null)
    val editor = mutableStateOf<CompanySkuEditor?>(null)
    val notice = mutableStateOf<LocalText?>(null)
    val hasDraft: Boolean get() = editor.value != null

    fun retireAttachment() {
        lifetime.retire()
        editor.value = editor.value?.let { if (it.frozen) it else it.copy(taxConfirmed = false) }
    }

    fun clear(denied: Boolean = false) {
        try { lifetime.retire(denied) }
        finally { editor.value = null; retainedActionId.value = null; notice.value = null }
    }
}

/** Active-entry-only native company form; never used by the training or central navigation root. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalCompanyCatalogPublicationCard(
    runtime: UkkeraRuntime,
    token: NavigationToken,
    drafts: LocalCompanyCatalogEntryDrafts,
    parentReady: Boolean,
    mayStartNew: Boolean,
    guardChanged: (draft: Boolean, working: Boolean) -> Unit,
    employeeAccessDenied: () -> Unit,
    activationStaged: (NavigationToken) -> Unit,
    workHost: PublicationCardWorkHost? = null,
) {
    val session = runtime.localSessionFor(token) ?: return
    val runtimePresentation by runtime.presentation.collectAsState()
    val attachmentKey = runtimePresentation.localAttachment
    val presentationIdentity = drafts.lifetime.identity
    val gateway = remember(session, attachmentKey) { session.companyCatalog }
    val language = LocalAppLanguage.current
    if (!gateway.configured) {
        Notice(posText(Res.string.pos_admin_native_local_company_publication_is_en, Res.string.pos_admin_native_local_company_publication_is_ar), info = true)
        return
    }
    val fallbackScope = rememberCoroutineScope()
    val effectiveWorkHost = workHost ?: remember(fallbackScope) { PublicationCardWorkHost(fallbackScope) }
    val cardWorkKey = "company-catalog"
    val hostWorking by effectiveWorkHost.isWorking(cardWorkKey).collectAsState()
    val latestToken by rememberUpdatedState(token)
    val latestParentReady by rememberUpdatedState(parentReady)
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
    var workingIsRead by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf(true) }
    // A failed initial read stays visible until explicit refresh. The sibling card's
    // busy/ready transitions must not create an automatic retry loop.
    var initialStatusRequested by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf(drafts.lifetime.accessDenied) }
    var status by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf<LocalCompanyCatalogStatus?>(null) }
    var editor by drafts.editor
    var review by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf<LocalCompanyCatalogReview?>(null) }
    var completed by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf<LocalCompanyCatalogCompleted?>(null) }
    var problem by remember(session, token.entryId, attachmentKey, presentationIdentity) {
        mutableStateOf<LocalServiceProblem?>(LocalServiceProblem.DENIED.takeIf { drafts.lifetime.accessDenied })
    }
    var nativeProblem by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf<SelfOwnedInstallationFailureV1?>(null) }
    var rejectionNotice by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf<LocalText?>(null) }
    var notice by drafts.notice
    var page by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableIntStateOf(0) }
    var stagedNeedsPending by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf(false) }
    // NEVER saveable, journaled, logged or submitted as a branch employee password.
    var headLogin by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf("") }
    var headSecret by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf("") }
    var approvedExact by remember(session, token.entryId, attachmentKey, presentationIdentity) { mutableStateOf(false) }

    fun entryOwns(): Boolean = drafts.lifetime.isCurrent(presentationIdentity) &&
        runtime.ownsLocalAttachment(session, latestToken, attachmentKey)
    fun owns(): Boolean = alive && entryOwns()
    fun callbackCurrent(): Boolean = owns() && runtime.navigator.isCurrent(latestToken)
    fun syncGuard() { if (owns()) latestGuard(editor != null || review != null, working) }
    fun unavailable(value: LocalServiceProblem, native: SelfOwnedInstallationFailureV1? = null) {
        com.ukkera.pos.diagnostics.PosDiag.warn(
            component = "catalog.full_form",
            event = "unavailable",
            fields = buildMap {
                put("problem", value.name)
                put("code", PosUiNoticeCodes.codeFor(value))
                if (native != null) put("nativeReason", native.name)
            },
        )
        if (value == LocalServiceProblem.DENIED) {
            headLogin = ""; headSecret = ""; approvedExact = false
            // Head authentication is a separate ceremony, not employee-session retirement.
            // Keep its exact original request/body; a refusal says nothing about earlier retention.
            if (native != SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED) {
                latestEmployeeAccessDenied()
                return
            }
        }
        problem = value; nativeProblem = native
        if (value == LocalServiceProblem.SESSION_ENDED) runtime.localSessionEnded(session)
    }
    fun adopt(result: LocalCompanyCatalogReviewResult) {
        when (result) {
            is LocalCompanyCatalogReviewResult.Review -> {
                retainedActionId = result.review.displayAction.originalActionId
                review = result.review; completed = null; editor = null
                headLogin = result.review.displayAction.headLogin; headSecret = ""; approvedExact = false
                notice = null; rejectionNotice = null
            }
            is LocalCompanyCatalogReviewResult.Completed -> {
                retainedActionId = result.publication.originalActionId
                completed = result.publication; review = null; editor = null; headSecret = ""; approvedExact = false
                rejectionNotice = null
                notice = posLocalText(Res.string.pos_admin_the_original_company_signing_complet_en, Res.string.pos_admin_the_original_company_signing_complet_ar)
            }
            is LocalCompanyCatalogReviewResult.Unavailable -> unavailable(result.problem, result.nativeReason)
        }
    }
    fun runAction(requireParentReady: Boolean = true, isRead: Boolean = false, secret: CharArray? = null, body: suspend (markStaged: () -> Unit) -> Unit): Boolean {
        if (!(if (isRead) owns() && runtime.navigator.isStructurallyCurrent(latestToken) else callbackCurrent()) || working || requireParentReady && !latestParentReady) { secret?.fill('\u0000'); return false }
        workingIsRead = isRead
        localWorking = true; problem = null; nativeProblem = null; rejectionNotice = null
        val ticket = ++generation
        var stagedCompleted = false
        syncGuard()
        val launched = effectiveWorkHost.launch(
            cardKey = cardWorkKey,
            secret = secret,
            onFinally = {
                if (owns() && generation == ticket) {
                    localWorking = false; work = null; syncGuard()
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
        val started = runAction(isRead = true) {
            val result = gateway.status()
            currentCoroutineContext().ensureActive()
            if (owns()) when (result) {
                is LocalCompanyCatalogStatusResult.Available -> {
                    drafts.lifetime.accessObserved(); status = result.status; page = 0
                }
                is LocalCompanyCatalogStatusResult.Unavailable -> { status = null; unavailable(result.problem, result.nativeReason) }
            }
        }
        if (started) initialStatusRequested = true
    }

    fun retirePresentation() {
        alive = false; generation++
        val retiringWork = work; work = null
        headSecret = ""; headLogin = ""; approvedExact = false
        review = null; completed = null; status = null; rejectionNotice = null; pendingRefreshRequested = false
        localWorking = false
        effectiveWorkHost.cancel(cardWorkKey)
        retiringWork?.cancel()
    }
    fun detachPresentationOnScroll() {
        alive = false; generation++
        headSecret = ""; headLogin = ""; approvedExact = false
        review = null; completed = null; status = null; rejectionNotice = null; pendingRefreshRequested = false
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
                // Survive LazyColumn scroll disposal: in-flight signing/publication keeps running on EntryViewModel.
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
    Surface(shape = RoundedCornerShape(16.dp), color = SurfaceWhite, border = BorderStroke(1.dp, Outline), shadowElevation = 1.dp) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Wave17IconHeader(
                glyph = Glyph.BOX,
                title = posText(Res.string.pos_admin_add_publish_product_en, Res.string.pos_admin_add_publish_product_ar),
                subtitle = posText(Res.string.pos_admin_enter_basic_product_details_sign_as_en, Res.string.pos_admin_enter_basic_product_details_sign_as_ar),
            )
            PosFixedProgressSlot(visible = working || loadingStatus)
            if (working) {
                val progressText = if (workingIsRead) {
                    posText(Res.string.pos_admin_loading_product_drafts_en, Res.string.pos_admin_loading_product_drafts_ar)
                } else {
                    posText(Res.string.pos_admin_saving_product_details_en, Res.string.pos_admin_saving_product_details_ar)
                }
                Text(progressText,
                    style = MaterialTheme.typography.bodySmall, color = Muted,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            problem?.let { Notice(localProblem(it), caution = true, screen = "catalog.full_form", code = "POS-CAT-010") }
            nativeProblem?.let {
                com.ukkera.pos.diagnostics.PosDiag.warn(
                    component = "catalog.full_form",
                    event = "native_problem",
                    fields = mapOf("reason" to it.name),
                )
                Notice(
                    posResolvedText(
                        language,
                        Res.string.pos_admin_native_result_read_the_original_reta_en,
                        Res.string.pos_admin_native_result_read_the_original_reta_ar,
                        posResolvedText(
                            language,
                            com.ukkera.pos.app.resources.Res.string.pos_w18_native_device_error_en,
                            com.ukkera.pos.app.resources.Res.string.pos_w18_native_device_error_ar,
                        ),
                    ),
                    caution = true,
                    code = "POS-CAT-028",
                    screen = "catalog.full_form",
                )
            }
            rejectionNotice?.let {
                Notice(
                    language.text(it),
                    caution = true,
                    code = "POS-CAT-031",
                    screen = "catalog.full_form",
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                )
            }
            notice?.let { Notice(language.text(it), info = true, screen = "catalog.full_form") }
            if (stagedNeedsPending) {
                PosPrimaryButton(
                    text = posText(Res.string.pos_w12_b3_open_pending_actions_en, Res.string.pos_w12_b3_open_pending_actions_ar),
                    glyph = Glyph.PENDING,
                    onClick = { runtime.openPendingDrawer() },
                    enabled = !working,
                )
            }
            val addNewEnabled by remember(ready, mayStartNew, status, editor, review) {
                derivedStateOf { ready && mayStartNew && status?.mayPrepareNewItem == true && editor == null && review == null }
            }
            if (statusPhase == PublicationStatusState.Ready && !addNewEnabled && editor == null && review == null && !working) {
                LaunchedEffect(ready, mayStartNew, status?.mayPrepareNewItem) {
                    PosUiNoticeCodes.logDisabledBlocker(
                        screen = "catalog.full_form",
                        action = "add_new_product",
                        codes = listOf(PosUiNoticeCodes.CAT_START_BLOCKED),
                        details = mapOf(
                            "ready" to ready.toString(),
                            "mayStartNew" to mayStartNew.toString(),
                            "statusLoaded" to (status != null).toString(),
                            "mayPrepareNewItem" to (status?.mayPrepareNewItem == true).toString(),
                        ),
                    )
                }
                Notice(
                    posText(Res.string.pos_workflow_full_form_start_blocked_en, Res.string.pos_workflow_full_form_start_blocked_ar),
                    info = true,
                    code = PosUiNoticeCodes.CAT_START_BLOCKED,
                    screen = "catalog.full_form",
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PosPrimaryButton(
                    text = posText(Res.string.pos_admin_add_new_product_en, Res.string.pos_admin_add_new_product_ar),
                    glyph = Glyph.PLUS,
                    onClick = {
                        if (callbackCurrent() && ready && mayStartNew && status?.mayPrepareNewItem == true) {
                            val canonicalEachId = canonicalStandardUnitId(session.display.companyId, "EA")
                            val branchCurrency = session.display.branchCurrency
                            editor = CompanySkuEditor(
                                baseUnitId = canonicalEachId,
                                baseUnitIdentity = canonicalEachId.value,
                                baseUnitCode = "EA",
                                unitDimension = UnitDimension.COUNT,
                                baseMaximumScale = 0,
                                quantityScale = 0,
                                taxCategory = "VAT_STANDARD",
                                taxPercent = "14",
                                inclusion = LocalCompanyPriceTaxInclusion.INCLUDED,
                                canPurchase = true,
                                currency = branchCurrency,
                            )
                            review = null; completed = null; headSecret = ""; approvedExact = false
                            retainedActionId = null
                            notice = null; problem = null; nativeProblem = null; stagedNeedsPending = false; syncGuard()
                        }
                    },
                    enabled = addNewEnabled,
                )
                PosSecondaryButton(
                    text = posText(Res.string.pos_admin_saved_drafts_en, Res.string.pos_admin_saved_drafts_ar),
                    glyph = Glyph.REFRESH,
                    onClick = { readStatus() },
                    enabled = !working && parentReady,
                )
            }

            editor?.let { draft ->
                val branchCurrency = session.display.branchCurrency
                val foodWorkflowEnabled = session.display.uiHints.allowedWorkflows?.contains(LocalWorkflow.FOOD) != false
                val missingIssues = remember(draft) { draft.missingReasons() }
                val isDraftComplete = missingIssues.isEmpty()
                CompanySkuEditorForm(
                    value = draft,
                    companyId = session.display.companyId,
                    enabled = ready && !draft.frozen,
                    branchCurrency = branchCurrency,
                    foodWorkflowEnabled = foodWorkflowEnabled,
                    edit = { changed ->
                        if (callbackCurrent() && ready && !draft.frozen) { editor = changed; syncGuard() }
                    },
                )
                if (!isDraftComplete && !draft.frozen) {
                    val missingLabels = missingIssues.map { issue ->
                        when (issue) {
                            CompanySkuValidationIssue.NAME -> posText(Res.string.pos_admin_product_name_english_en, Res.string.pos_admin_product_name_english_ar)
                            CompanySkuValidationIssue.SKU_CODE -> posText(Res.string.pos_admin_sku_code_e_g_water01_en, Res.string.pos_admin_sku_code_e_g_water01_ar)
                            CompanySkuValidationIssue.PRICE -> posText(Res.string.pos_r2_currency_selling_price_en, Res.string.pos_r2_currency_selling_price_ar, language.currencyLabel(branchCurrency))
                            CompanySkuValidationIssue.TAX -> posText(Res.string.pos_admin_tax_en, Res.string.pos_admin_tax_ar)
                            CompanySkuValidationIssue.TAX_CONFIRM -> posText(Res.string.pos_admin_i_confirm_the_tax_rate_and_price_inc_en, Res.string.pos_admin_i_confirm_the_tax_rate_and_price_inc_ar)
                            CompanySkuValidationIssue.UNIT -> posText(Res.string.pos_workflow_full_form_field_unit_en, Res.string.pos_workflow_full_form_field_unit_ar)
                            CompanySkuValidationIssue.PACK_CONVERSION -> posText(Res.string.pos_workflow_full_form_field_pack_en, Res.string.pos_workflow_full_form_field_pack_ar)
                            CompanySkuValidationIssue.VARIANTS -> posText(Res.string.pos_workflow_full_form_field_variants_en, Res.string.pos_workflow_full_form_field_variants_ar)
                            CompanySkuValidationIssue.ATTRIBUTES -> posText(Res.string.pos_workflow_full_form_field_attributes_en, Res.string.pos_workflow_full_form_field_attributes_ar)
                            CompanySkuValidationIssue.DEPOSIT -> posText(Res.string.pos_workflow_full_form_field_deposit_en, Res.string.pos_workflow_full_form_field_deposit_ar)
                            CompanySkuValidationIssue.EXPIRY -> posText(Res.string.pos_workflow_full_form_field_expiry_en, Res.string.pos_workflow_full_form_field_expiry_ar)
                            CompanySkuValidationIssue.RETURN_PROMISE -> posText(Res.string.pos_workflow_full_form_field_returns_en, Res.string.pos_workflow_full_form_field_returns_ar)
                            CompanySkuValidationIssue.TEMPLATE_RULES -> posText(Res.string.pos_workflow_full_form_field_template_en, Res.string.pos_workflow_full_form_field_template_ar)
                        }
                    }
                    LaunchedEffect(missingIssues) {
                        PosUiNoticeCodes.logDisabledBlocker(
                            screen = "catalog.full_form",
                            action = "retain_proposal",
                            codes = listOf(PosUiNoticeCodes.CAT_FULL_FORM_INCOMPLETE),
                            details = mapOf("missing" to missingIssues.joinToString(",") { it.name }),
                        )
                    }
                    Notice(
                        text = posText(
                            Res.string.pos_workflow_full_form_missing_fields_en,
                            Res.string.pos_workflow_full_form_missing_fields_ar,
                            missingLabels.joinToString(" · "),
                        ),
                        info = true,
                        code = PosUiNoticeCodes.CAT_FULL_FORM_INCOMPLETE,
                        screen = "catalog.full_form",
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosPrimaryButton(
                        text = posResolvedText(language, Res.string.pos_admin_retain_exact_proposal_and_review_not_en, Res.string.pos_admin_retain_exact_proposal_and_review_not_ar),
                        glyph = Glyph.CHECK,
                        onClick = {
                            if (!callbackCurrent() || working || !latestParentReady) return@PosPrimaryButton
                            val exactDraft = try {
                                editor?.toDraft()
                            }
                            catch (_: IllegalArgumentException) { unavailable(LocalServiceProblem.INVALID_INPUT); null }
                            catch (_: CharacterCodingException) { unavailable(LocalServiceProblem.INVALID_INPUT); null }
                            if (exactDraft == null) return@PosPrimaryButton
                            val template = draft.template
                            // Retention may complete even if its reply is lost. Keep the exact unit,
                            // conversion and commercial content until its original has been read.
                            editor = draft.copy(frozen = true)
                            runAction {
                                val result = when (template) {
                                    CompanySkuTemplate.RETAIL -> gateway.prepare(exactDraft)
                                    CompanySkuTemplate.INGREDIENT -> gateway.prepareIngredient(LocalCompanyIngredientSkuDraft(exactDraft))
                                    CompanySkuTemplate.FOOD_OUTPUT -> gateway.prepareFoodOutput(LocalCompanyFoodOutputSkuDraft(exactDraft))
                                }
                                currentCoroutineContext().ensureActive()
                                if (owns()) adopt(result)
                            }
                        },
                        enabled = ready && isDraftComplete && mayStartNew,
                    )
                    PosSecondaryButton(
                        text = posResolvedText(language, Res.string.pos_admin_cancel_en, Res.string.pos_admin_cancel_ar),
                        onClick = {
                            if (callbackCurrent() && ready) {
                                editor = null; syncGuard()
                                notice = posLocalText(Res.string.pos_admin_draft_closed_any_saved_proposal_rema_en, Res.string.pos_admin_draft_closed_any_saved_proposal_rema_ar)
                            }
                        },
                        enabled = ready && !draft.frozen,
                    )
                }
                if (draft.frozen) Notice(posResolvedText(language, Res.string.pos_admin_this_proposal_is_frozen_after_retent_en, Res.string.pos_admin_this_proposal_is_frozen_after_retent_ar), info = true, screen = "catalog.full_form")
            }

            if (review == null && completed == null) retainedActionId?.let { original ->
                PosSecondaryButton(
                    text = posResolvedText(language, Res.string.pos_admin_read_same_original_publication_befor_en, Res.string.pos_admin_read_same_original_publication_befor_ar),
                    onClick = {
                        runAction(isRead = true) {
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
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Wave17IconHeader(
                        glyph = Glyph.SHIELD,
                        title = posResolvedText(language, Res.string.pos_admin_approve_sign_product_en, Res.string.pos_admin_approve_sign_product_ar),
                        subtitle = posResolvedText(language, Res.string.pos_admin_company_approver_en, Res.string.pos_admin_company_approver_ar, exact.displayAction.companyName, exact.displayAction.headName, exact.displayAction.headLogin),
                        trailing = {
                            Wave18InfoDetailsButton(
                                title = posText(Res.string.pos_w17_cp_tech_signing_title_en, Res.string.pos_w17_cp_tech_signing_title_ar),
                                subtitle = posText(Res.string.pos_w17_cp_tech_signing_sub_en, Res.string.pos_w17_cp_tech_signing_sub_ar),
                                entries = listOf(
                                    PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_admin_original_native_action_cb1175_en, Res.string.pos_admin_original_native_action_cb1175_ar), exact.displayAction.originalActionId.value),
                                    PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_admin_endorsed_signing_key_identity_en, Res.string.pos_admin_endorsed_signing_key_identity_ar), exact.displayAction.signingKeyId.value),
                                    PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_admin_company_organization_en, Res.string.pos_admin_company_organization_ar), "${exact.displayAction.proposal.company.companyId.value} / ${exact.displayAction.proposal.company.organizationId.value}"),
                                    PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_admin_root_fingerprint_en, Res.string.pos_admin_root_fingerprint_ar), exact.displayAction.rootFingerprint),
                                    PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_admin_content_sha_256_en, Res.string.pos_admin_content_sha_256_ar), exact.displayAction.proposal.contentDigest.value),
                                ),
                            )
                        },
                    )
                    CompanySkuPreview(exact.preview, session.display.branchCurrency)
                    Wave17ResponsivePair(
                        first = {
                            OutlinedTextField(
                                headLogin,
                                { if (callbackCurrent() && ready && it.length <= 128) headLogin = it },
                                label = { Text(posText(Res.string.pos_admin_company_head_login_en, Res.string.pos_admin_company_head_login_ar)) },
                                singleLine = true,
                                enabled = ready,
                                shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                        second = {
                            PosPasswordField(
                                value = headSecret,
                                onValueChange = { if (callbackCurrent() && ready && it.length <= 256) headSecret = it },
                                label = posText(Res.string.pos_admin_company_head_password_en, Res.string.pos_admin_company_head_password_ar),
                                enabled = ready,
                            )
                        },
                    )
                    CompanyCheck(posResolvedText(language, Res.string.pos_admin_i_approve_this_product_price_and_tax_en, Res.string.pos_admin_i_approve_this_product_price_and_tax_ar), approvedExact, ready) { approvedExact = it }
                    val approveEnabled = ready && approvedExact && headSecret.length in 4..256 && headLogin.isNotBlank()
                    if (!approveEnabled && ready && !gateway.supportsAutoSign) {
                        LaunchedEffect(approvedExact, headLogin.isBlank(), headSecret.length in 4..256) {
                            PosUiNoticeCodes.logDisabledBlocker(
                                screen = "catalog.full_form",
                                action = "approve_product",
                                codes = listOf(PosUiNoticeCodes.CAT_APPROVE_INCOMPLETE),
                                details = mapOf(
                                    "approvedChecked" to approvedExact.toString(),
                                    "hasLogin" to headLogin.isNotBlank().toString(),
                                    "passwordValid" to (headSecret.length in 4..256).toString(),
                                ),
                            )
                        }
                        Notice(
                            posText(Res.string.pos_workflow_full_form_approve_hint_en, Res.string.pos_workflow_full_form_approve_hint_ar),
                            info = true,
                            code = PosUiNoticeCodes.CAT_APPROVE_INCOMPLETE,
                            screen = "catalog.full_form",
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (gateway.supportsAutoSign) {
                            PosPrimaryButton(
                                text = posText(Res.string.pos_w12_b3_approve_and_activate_en, Res.string.pos_w12_b3_approve_and_activate_ar),
                                glyph = Glyph.CHECK,
                                onClick = {
                                    runAction { markStaged ->
                                        when (val approved = gateway.autoApprove(exact)) {
                                            is LocalCompanyCatalogApprovalResult.Completed -> {
                                                val staged = gateway.stageActivation(approved.publication.originalActionId)
                                                currentCoroutineContext().ensureActive()
                                                when (staged) {
                                                    is LocalStageResult.Staged -> {
                                                        val submitted = session.workflows.submit(staged.operation.operationId)
                                                        currentCoroutineContext().ensureActive()
                                                        when (submitted) {
                                                            is LocalOperationResult.Recorded -> {
                                                                val acked = session.workflows.acknowledgeRecorded(submitted.operationId) is LocalAcknowledgementResult.Acknowledged
                                                                runtime.notifyPendingChanged()
                                                                if (submitted.decision == LocalRecordedDecision.APPLIED) {
                                                                    if (entryOwns()) {
                                                                        notice = if (acked) {
                                                                            posLocalText(Res.string.pos_w12_b3_activated_live_en, Res.string.pos_w12_b3_activated_live_ar)
                                                                        } else {
                                                                            posLocalText(Res.string.pos_w12_b3_activation_pending_notice_en, Res.string.pos_w12_b3_activation_pending_notice_ar)
                                                                        }
                                                                        markStaged()
                                                                    }
                                                                    if (owns()) {
                                                                        rejectionNotice = null
                                                                        review = null; completed = null
                                                                        stagedNeedsPending = !acked
                                                                        pendingRefreshRequested = true
                                                                    }
                                                                } else {
                                                                    if (entryOwns()) {
                                                                        notice = null
                                                                        markStaged()
                                                                    }
                                                                    if (owns()) {
                                                                        rejectionNotice = submitted.message
                                                                        review = null; completed = null
                                                                        stagedNeedsPending = !acked
                                                                        pendingRefreshRequested = true
                                                                    }
                                                                }
                                                            }
                                                            is LocalOperationResult.Pending,
                                                            is LocalOperationResult.Unresolved,
                                                            -> {
                                                                runtime.notifyPendingChanged()
                                                                if (entryOwns()) {
                                                                    notice = posLocalText(Res.string.pos_w12_b3_activation_pending_notice_en, Res.string.pos_w12_b3_activation_pending_notice_ar)
                                                                    markStaged()
                                                                }
                                                                if (owns()) {
                                                                    rejectionNotice = null
                                                                    review = null; completed = null
                                                                    stagedNeedsPending = true
                                                                    pendingRefreshRequested = true
                                                                }
                                                            }
                                                        }
                                                    }
                                                    is LocalStageResult.Uncertain -> {
                                                        runtime.notifyPendingChanged()
                                                        if (entryOwns()) {
                                                            notice = posLocalText(Res.string.pos_admin_activation_retention_is_uncertain_ch_en, Res.string.pos_admin_activation_retention_is_uncertain_ch_ar)
                                                            markStaged()
                                                        }
                                                        if (owns()) {
                                                            review = null; completed = approved.publication
                                                            stagedNeedsPending = true
                                                            pendingRefreshRequested = true
                                                        }
                                                    }
                                                    is LocalStageResult.NotStaged -> if (owns()) {
                                                        adopt(LocalCompanyCatalogReviewResult.Completed(approved.publication))
                                                        unavailable(staged.problem)
                                                    }
                                                }
                                            }
                                            is LocalCompanyCatalogApprovalResult.Unavailable -> if (owns()) unavailable(approved.problem, approved.nativeReason)
                                        }
                                    }
                                },
                                enabled = ready,
                            )
                        }
                        PosPrimaryButton(
                            text = posResolvedText(language, Res.string.pos_admin_approve_sign_product_en, Res.string.pos_admin_approve_sign_product_ar),
                            glyph = Glyph.SHIELD,
                            onClick = {
                                val password = headSecret.toCharArray(); headSecret = ""; approvedExact = false
                                if (!runAction(secret = password) {
                                    try {
                                        val result = gateway.approve(exact, headLogin, password)
                                        currentCoroutineContext().ensureActive()
                                        if (owns()) when (result) {
                                            is LocalCompanyCatalogApprovalResult.Completed -> adopt(LocalCompanyCatalogReviewResult.Completed(result.publication))
                                            is LocalCompanyCatalogApprovalResult.Unavailable -> unavailable(result.problem, result.nativeReason)
                                        }
                                    } finally { password.fill('\u0000') }
                                }) password.fill('\u0000')
                            },
                            enabled = approveEnabled,
                        )
                        PosSecondaryButton(
                            text = posResolvedText(language, Res.string.pos_admin_refresh_review_en, Res.string.pos_admin_refresh_review_ar),
                            onClick = {
                                headSecret = ""; approvedExact = false
                                runAction(isRead = true) {
                                    val result = gateway.review(exact.displayAction.originalActionId)
                                    currentCoroutineContext().ensureActive()
                                    if (owns()) adopt(result)
                                }
                            },
                            enabled = ready,
                        )
                    }
                }
            }

            completed?.let { signed ->
                HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Wave17IconHeader(
                        glyph = Glyph.CHECK_CIRCLE,
                        title = posResolvedText(language, Res.string.pos_admin_signed_ready_to_activate_in_branch_en, Res.string.pos_admin_signed_ready_to_activate_in_branch_ar),
                        subtitle = posResolvedText(language, Res.string.pos_admin_stage_branch_activation_below_to_mak_en, Res.string.pos_admin_stage_branch_activation_below_to_mak_ar),
                    )
                    CompanySkuPreview(signed.preview, session.display.branchCurrency)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosPrimaryButton(
                            text = posText(Res.string.pos_w12_b3_activate_now_en, Res.string.pos_w12_b3_activate_now_ar),
                            glyph = Glyph.CHECK,
                            onClick = {
                                runAction { markStaged ->
                                    val result = gateway.stageActivation(signed.originalActionId)
                                    currentCoroutineContext().ensureActive()
                                    val entryOwned = entryOwns()
                                    when (result) {
                                        is LocalStageResult.Staged -> {
                                            val submitted = session.workflows.submit(result.operation.operationId)
                                            currentCoroutineContext().ensureActive()
                                            when (submitted) {
                                                is LocalOperationResult.Recorded -> {
                                                    val acked = session.workflows.acknowledgeRecorded(submitted.operationId) is LocalAcknowledgementResult.Acknowledged
                                                    runtime.notifyPendingChanged()
                                                    if (submitted.decision == LocalRecordedDecision.APPLIED) {
                                                        if (entryOwned) {
                                                            notice = if (acked) {
                                                                posLocalText(Res.string.pos_w12_b3_activated_live_en, Res.string.pos_w12_b3_activated_live_ar)
                                                            } else {
                                                                posLocalText(Res.string.pos_w12_b3_activation_pending_notice_en, Res.string.pos_w12_b3_activation_pending_notice_ar)
                                                            }
                                                            markStaged()
                                                        }
                                                        if (owns()) {
                                                            rejectionNotice = null
                                                            completed = null
                                                            stagedNeedsPending = !acked
                                                            pendingRefreshRequested = true
                                                        }
                                                    } else {
                                                        if (entryOwned) {
                                                            notice = null
                                                            markStaged()
                                                        }
                                                        if (owns()) {
                                                            rejectionNotice = submitted.message
                                                            completed = null
                                                            stagedNeedsPending = !acked
                                                            pendingRefreshRequested = true
                                                        }
                                                    }
                                                }
                                                is LocalOperationResult.Pending,
                                                is LocalOperationResult.Unresolved,
                                                -> {
                                                    runtime.notifyPendingChanged()
                                                    if (entryOwned) {
                                                        notice = posLocalText(Res.string.pos_w12_b3_activation_pending_notice_en, Res.string.pos_w12_b3_activation_pending_notice_ar)
                                                        markStaged()
                                                    }
                                                    if (owns()) {
                                                        rejectionNotice = null
                                                        completed = null
                                                        stagedNeedsPending = true
                                                        pendingRefreshRequested = true
                                                    }
                                                }
                                            }
                                        }
                                        is LocalStageResult.NotStaged -> if (owns()) unavailable(result.problem)
                                        is LocalStageResult.Uncertain -> {
                                            runtime.notifyPendingChanged()
                                            if (entryOwned) {
                                                notice = posLocalText(Res.string.pos_admin_activation_retention_is_uncertain_ch_en, Res.string.pos_admin_activation_retention_is_uncertain_ch_ar)
                                                markStaged()
                                            }
                                            if (owns()) {
                                                unavailable(LocalServiceProblem.STORAGE_UNCERTAIN)
                                                stagedNeedsPending = true
                                                pendingRefreshRequested = true
                                            }
                                        }
                                    }
                                }
                            },
                            enabled = ready,
                        )
                        PosSecondaryButton(
                            text = posResolvedText(language, Res.string.pos_admin_stage_branch_activation_no_signing_o_en, Res.string.pos_admin_stage_branch_activation_no_signing_o_ar),
                            onClick = {
                                runAction { markStaged ->
                                    val result = gateway.stageActivation(signed.originalActionId)
                                    currentCoroutineContext().ensureActive()
                                    val entryOwned = entryOwns()
                                    when (result) {
                                        is LocalStageResult.Staged -> {
                                            runtime.notifyPendingChanged()
                                            if (entryOwned) {
                                                notice = posLocalText(Res.string.pos_admin_branch_activation_staged_submit_it_i_en, Res.string.pos_admin_branch_activation_staged_submit_it_i_ar)
                                                markStaged()
                                            }
                                            if (owns()) {
                                                stagedNeedsPending = true
                                                pendingRefreshRequested = true
                                            }
                                        }
                                        is LocalStageResult.NotStaged -> if (owns()) unavailable(result.problem)
                                        is LocalStageResult.Uncertain -> {
                                            runtime.notifyPendingChanged()
                                            if (entryOwned) {
                                                notice = posLocalText(Res.string.pos_admin_activation_retention_is_uncertain_ch_en, Res.string.pos_admin_activation_retention_is_uncertain_ch_ar)
                                                markStaged()
                                            }
                                            if (owns()) {
                                                unavailable(LocalServiceProblem.STORAGE_UNCERTAIN)
                                                stagedNeedsPending = true
                                                pendingRefreshRequested = true
                                            }
                                        }
                                    }
                                }
                            },
                            enabled = ready,
                        )
                    }
                }
            }

            status?.takeIf { it.references.isNotEmpty() }?.let { retained ->
                HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
                Text(
                    posResolvedText(
                        language,
                        Res.string.pos_w18_cp_saved_proposals_heading_en,
                        Res.string.pos_w18_cp_saved_proposals_heading_ar,
                        language.digits(retained.references.size.toString()),
                    ),
                    style = MaterialTheme.typography.titleSmall,
                )
                retained.references.drop(page * 8).take(8).forEachIndexed { idx, reference ->
                    val numberText = language.digits((page * 8 + idx + 1).toString())
                    val proposalLabel = posResolvedText(
                        language,
                        Res.string.pos_w18_cp_proposal_item_en,
                        Res.string.pos_w18_cp_proposal_item_ar,
                        numberText,
                    )
                    val canOpen = reference.phase != CompanyBusinessPublicationPhase.SIGNING_INTENT
                    val openEnabled = ready && (editor == null || editor?.frozen == true && editor?.publicationId == reference.publicationId)
                    PosListCard(
                        title = proposalLabel,
                        leadingGlyph = Glyph.BOX,
                        onClick = if (canOpen) {
                            {
                                runAction(isRead = true) {
                                    val result = gateway.review(reference.originalActionId)
                                    currentCoroutineContext().ensureActive()
                                    if (owns()) adopt(result)
                                }
                            }
                        } else null,
                        enabled = if (canOpen) openEnabled else true,
                        statusPill = {
                            StatusPill(
                                language.text(reference.phase.authoringLabel()),
                                caution = reference.phase == CompanyBusinessPublicationPhase.SIGNING_INTENT,
                                info = reference.phase != CompanyBusinessPublicationPhase.SIGNING_INTENT,
                            )
                        },
                        infoDetailsTitle = proposalLabel,
                        infoDetailsEntries = listOf(
                            PosTechnicalDetailEntry(posText(Res.string.pos_w18_cp_publication_ref_label_en, Res.string.pos_w18_cp_publication_ref_label_ar), reference.publicationId.value),
                            PosTechnicalDetailEntry(posText(Res.string.pos_w18_cp_action_ref_label_en, Res.string.pos_w18_cp_action_ref_label_ar), reference.originalActionId.value),
                        ),
                    )
                }
                if (retained.references.size > 8) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosSecondaryButton(text = posResolvedText(language, Res.string.pos_admin_previous_en, Res.string.pos_admin_previous_ar), onClick = { if (callbackCurrent()) page-- }, enabled = ready && page > 0)
                    PosSecondaryButton(text = posResolvedText(language, Res.string.pos_admin_next_en, Res.string.pos_admin_next_ar), onClick = { if (callbackCurrent()) page++ }, enabled = ready && (page + 1) * 8 < retained.references.size)
                }
            }
        }
    }
}

internal enum class CompanySkuValidationIssue {
    NAME, SKU_CODE, PRICE, TAX, TAX_CONFIRM, UNIT, PACK_CONVERSION,
    VARIANTS, ATTRIBUTES, DEPOSIT, EXPIRY, RETURN_PROMISE, TEMPLATE_RULES,
}

internal enum class CompanySkuTemplate { RETAIL, INGREDIENT, FOOD_OUTPUT }

internal data class CompanyVariantAxisEditor(
    val identity: String = DomainId.random().value, val code: String = "", val values: String = "", val selected: String = "",
) {
    val complete: Boolean get() = identity.length == 36 && code.isNotBlank() &&
        values.lines().filter { it.isNotEmpty() }.size in 1..LocalCompanyProductDraftProfile.MAX_AXIS_VALUES &&
        selected.isNotEmpty() && selected in values.lines()
    fun axis(): VariantAxis = VariantAxis(DomainId(identity), Code.exact(code), values.lines().filter { it.isNotEmpty() }.map { Code.exact(it) })
    fun selection(): VariantValue = VariantValue(DomainId(identity), Code.exact(selected))
}

internal enum class CompanyAttributeType { TEXT, DECIMAL, FLAG }
internal data class CompanyProductAttributeEditor(val key: String = "", val type: CompanyAttributeType = CompanyAttributeType.TEXT, val value: String = "") {
    val complete: Boolean get() = key.isNotBlank() && when (type) {
        CompanyAttributeType.TEXT, CompanyAttributeType.DECIMAL -> value.isNotBlank()
        CompanyAttributeType.FLAG -> value == "true" || value == "false"
    }
    fun attribute(): CatalogAttribute = CatalogAttribute(Code.exact(key), when (type) {
        CompanyAttributeType.TEXT -> CatalogAttributeValue.Text(Code.exact(value))
        CompanyAttributeType.DECIMAL -> CatalogAttributeValue.Decimal(ExactDecimal.parse(normalizeLocalNumber(value).trim()))
        CompanyAttributeType.FLAG -> CatalogAttributeValue.Flag(when (value) { "true" -> true; "false" -> false; else -> error("Invalid flag") })
    })
}

internal data class CompanySkuEditor(
    val publicationId: DomainId = DomainId.random(), val skuId: DomainId = DomainId.random(),
    val productId: DomainId = DomainId.random(), val baseUnitId: DomainId = DomainId.random(),
    val priceRuleId: DomainId = DomainId.random(), val taxPolicyId: DomainId = DomainId.random(),
    val englishName: String = "", val arabicName: String = "", val code: String = "", val barcodes: String = "",
    val price: String = "", val taxCategory: String = "", val taxPercent: String = "",
    val inclusion: LocalCompanyPriceTaxInclusion? = null, val canPurchase: Boolean = false, val taxConfirmed: Boolean = false,
    val quantityScale: Int = 0, val tracking: LocalCompanyStockTracking = LocalCompanyStockTracking.QUANTITY,
    val requiresExpiry: Boolean = false, val template: CompanySkuTemplate = CompanySkuTemplate.RETAIL, val frozen: Boolean = false,
    val returnPromiseEnabled: Boolean = false, val returnPolicyId: String = "", val returnPolicyRevision: String = "",
    val returnCategory: String = "", val returnEnglishTerms: String = "", val returnArabicTerms: String = "",
    val changeOfMindReceiptWindowDays: String = "", val defectiveReceiptWindowDays: String = "",
    val defectiveResolutionDays: String = "",
    val baseUnitIdentity: String = baseUnitId.value, val baseUnitCode: String = "",
    val unitDimension: UnitDimension? = null, val baseMaximumScale: Int? = null,
    val packEnabled: Boolean = false, val packUnitIdentity: String = DomainId.random().value,
    val packUnitCode: String = "", val packMaximumScale: Int? = null,
    val conversionIdentity: String = DomainId.random().value,
    val conversionNumerator: String = "", val conversionDenominator: String = "",
    val productIdentity: String = productId.value, val defineProduct: Boolean = false,
    val productEnglishName: String = "", val productArabicName: String = "", val productCategories: String = "",
    val variantAxes: List<CompanyVariantAxisEditor> = emptyList(), val productAttributes: List<CompanyProductAttributeEditor> = emptyList(),
    val declareAllowedVariantCombinations: Boolean = false,
    val allowedVariantCombinations: List<List<VariantValue>> = emptyList(),
    val containerDepositEnabled: Boolean = false,
    val depositAmount: String = "",
    val depositLiabilityMappingId: String = "",
    val depositTaxCategoryId: String = "",
    val currency: Currency = Currency.EGP,
) {
    val canAddContainerDeposit: Boolean get() = template == CompanySkuTemplate.RETAIL &&
        tracking == LocalCompanyStockTracking.QUANTITY && quantityScale == 0 && unitDimension == UnitDimension.COUNT

    private fun containerDeposit(): LocalCompanyContainerDepositDraft? {
        val amount = parseRetailMoney(normalizeLocalNumber(depositAmount).trim(), currency)?.takeIf { it.minor > 0 } ?: return null
        return try {
            LocalCompanyContainerDepositDraft(amount, DomainId(depositLiabilityMappingId), DomainId(depositTaxCategoryId))
        } catch (_: IllegalArgumentException) { null }
    }

    val containerDepositComplete: Boolean get() =
        !containerDepositEnabled || canAddContainerDeposit && containerDeposit() != null

    val allowedVariantCombinationsComplete: Boolean get() {
        if (!defineProduct || !declareAllowedVariantCombinations) return true
        if (allowedVariantCombinations.size !in 1..LocalCompanyProductDraftProfile.MAX_ALLOWED_VARIANT_COMBINATIONS ||
            variantAxes.map { it.identity }.distinct().size != variantAxes.size) return false
        if (allowedVariantCombinations.map { row -> row.sortedBy { it.axisId.value } }.distinct().size != allowedVariantCombinations.size)
            return false
        if (allowedVariantCombinations.any { row ->
            row.size != variantAxes.size || row.map { it.axisId }.distinct().size != row.size ||
                variantAxes.any { axis -> row.singleOrNull { it.axisId.value == axis.identity }?.value?.original !in axis.values.lines() }
        }) return false
        return allowedVariantCombinations.any { row -> variantAxes.all { axis ->
            row.singleOrNull { it.axisId.value == axis.identity }?.value?.original == axis.selected
        } }
    }

    fun selectedVariantCombination(): List<VariantValue>? {
        if (variantAxes.size > 16 || variantAxes.any { !it.complete }) return null
        return try {
            variantAxes.map { it.selection() }.takeIf { row -> row.map { it.axisId }.distinct().size == row.size }
        } catch (_: IllegalArgumentException) { null }
    }

    val returnPromisePeriodsValid: Boolean get() =
        validOptionalReturnPromiseDays(changeOfMindReceiptWindowDays, 14) &&
            validOptionalReturnPromiseDays(defectiveReceiptWindowDays, 30) &&
            validOptionalReturnPromiseDays(defectiveResolutionDays, 1, 7) &&
            (defectiveReceiptWindowDays.isEmpty() == defectiveResolutionDays.isEmpty())

    fun missingReasons(): List<CompanySkuValidationIssue> = buildList {
        if (englishName.isBlank() && arabicName.isBlank()) add(CompanySkuValidationIssue.NAME)
        val cleanCode = normalizeLocalDigits(code).trim()
        val codeOk = cleanCode.length in 1..96 && cleanCode.all { it.code in 0x21..0x7e }
        if (!codeOk) add(CompanySkuValidationIssue.SKU_CODE)
        val cleanPrice = normalizeLocalNumber(price).trim()
        val zeroDecimal = ExactDecimal.parse("0")
        val priceOk = cleanPrice.isNotEmpty() && runCatching { ExactDecimal.parse(cleanPrice, maxFractionDigits = 8) }.getOrNull()?.let { it >= zeroDecimal } == true
        if (!priceOk) add(CompanySkuValidationIssue.PRICE)
        val cleanTax = normalizeLocalNumber(taxPercent).trim()
        val taxOk = taxCategory.isNotBlank() && inclusion != null && cleanTax.isNotEmpty() &&
            runCatching { ExactDecimal.parse(cleanTax, maxFractionDigits = 8) }.getOrNull()?.let { it >= zeroDecimal } == true
        if (!taxOk) add(CompanySkuValidationIssue.TAX)
        if (!taxConfirmed) add(CompanySkuValidationIssue.TAX_CONFIRM)
        val unitOk = productIdentity.length == 36 &&
            quantityScale in 0..6 &&
            (tracking != LocalCompanyStockTracking.SERIAL || quantityScale == 0) &&
            baseUnitIdentity.length == 36 &&
            baseUnitCode.isNotEmpty() &&
            unitDimension != null &&
            baseMaximumScale?.let { it in 0..6 && quantityScale <= it } == true &&
            (tracking != LocalCompanyStockTracking.SERIAL || unitDimension == UnitDimension.COUNT)
        if (!unitOk) add(CompanySkuValidationIssue.UNIT)
        val variantsOk = variantAxes.size <= 16 && variantAxes.all { it.complete } && allowedVariantCombinationsComplete
        if (!variantsOk) add(CompanySkuValidationIssue.VARIANTS)
        val attributesOk = !defineProduct || (
            productCategories.lines().filter { it.isNotEmpty() }.size <= 32 &&
                productAttributes.size <= 32 &&
                productAttributes.all { it.complete }
            )
        if (!attributesOk) add(CompanySkuValidationIssue.ATTRIBUTES)
        if (!containerDepositComplete) add(CompanySkuValidationIssue.DEPOSIT)
        val packOk = !packEnabled || (
            packUnitIdentity.length == 36 &&
                conversionIdentity.length == 36 &&
                packUnitCode.isNotEmpty() &&
                packMaximumScale?.let { it in 0..6 } == true &&
                normalizeLocalDigits(conversionNumerator).trim().toLongOrNull()?.let { it > 0 } == true &&
                normalizeLocalDigits(conversionDenominator).trim().toLongOrNull()?.let { it > 0 } == true
            )
        if (!packOk) add(CompanySkuValidationIssue.PACK_CONVERSION)
        if (requiresExpiry && tracking != LocalCompanyStockTracking.LOT) add(CompanySkuValidationIssue.EXPIRY)
        val returnsOk = !returnPromiseEnabled || (
            template == CompanySkuTemplate.RETAIL &&
                returnPolicyId.length == 36 &&
                normalizeLocalDigits(returnPolicyRevision).trim().toLongOrNull()?.let { it >= 0 } == true &&
                returnCategory.isNotBlank() &&
                (returnEnglishTerms.isNotBlank() || returnArabicTerms.isNotBlank()) &&
                returnPromisePeriodsValid
            )
        if (!returnsOk) add(CompanySkuValidationIssue.RETURN_PROMISE)
        val templateOk = when (template) {
            CompanySkuTemplate.RETAIL -> true
            CompanySkuTemplate.INGREDIENT -> canPurchase && tracking in setOf(LocalCompanyStockTracking.QUANTITY, LocalCompanyStockTracking.LOT)
            CompanySkuTemplate.FOOD_OUTPUT -> !canPurchase && tracking == LocalCompanyStockTracking.QUANTITY && !requiresExpiry
        }
        if (!templateOk) add(CompanySkuValidationIssue.TEMPLATE_RULES)
    }

    val complete: Boolean get() = missingReasons().isEmpty()
    fun toDraft(): LocalCompanySkuDraft? {
        if (!complete) return null
        val selectedProductId = DomainId(productIdentity)
        val product = if (!defineProduct) null else LocalCompanyProductDraft(
            if (productEnglishName.isEmpty() && productArabicName.isEmpty()) englishName else productEnglishName,
            if (productEnglishName.isEmpty() && productArabicName.isEmpty()) arabicName else productArabicName,
            productCategories.lines().filter { it.isNotEmpty() }.map(::DomainId), variantAxes.map { it.axis() }, productAttributes.map { it.attribute() },
            allowedVariantCombinations = if (declareAllowedVariantCombinations) allowedVariantCombinations.map { it.toList() } else null)
        val base = CatalogUnit(DomainId(baseUnitIdentity), Code.exact(baseUnitCode), requireNotNull(unitDimension), requireNotNull(baseMaximumScale))
        val pack = if (!packEnabled) null else CatalogUnit(DomainId(packUnitIdentity), Code.exact(packUnitCode), base.dimension, requireNotNull(packMaximumScale))
        val conversions = if (pack == null) emptyList() else listOf(ProductUnitConversion(DomainId(conversionIdentity), Revision(0),
            selectedProductId, pack.id, base.id, UnitConversionRate.ratio(
                requireNotNull(normalizeLocalDigits(conversionNumerator).trim().toLongOrNull()),
                requireNotNull(normalizeLocalDigits(conversionDenominator).trim().toLongOrNull()))))
        val cleanCode = normalizeLocalDigits(code).trim()
        val cleanPrice = normalizeLocalNumber(price).trim()
        val cleanTaxPercent = normalizeLocalNumber(taxPercent).trim()
        val cleanBarcodes = barcodes.lines().map { normalizeLocalDigits(it) }.filter { it.isNotEmpty() }
        return LocalCompanySkuDraft(publicationId, skuId, selectedProductId, base.id,
        priceRuleId, taxPolicyId, englishName, arabicName, cleanCode, cleanBarcodes,
        cleanPrice, taxCategory, cleanTaxPercent, requireNotNull(inclusion), canPurchase, quantityScale, tracking, requiresExpiry,
        if (!returnPromiseEnabled) null else LocalCompanyReturnPromiseDraft(DomainId(returnPolicyId),
            Revision(requireNotNull(normalizeLocalDigits(returnPolicyRevision).trim().toLongOrNull())), returnCategory, returnEnglishTerms, returnArabicTerms,
            changeOfMindReceiptWindowDays = optionalReturnPromiseDays(changeOfMindReceiptWindowDays),
            defectiveReceiptWindowDays = optionalReturnPromiseDays(defectiveReceiptWindowDays),
            defectiveResolutionDays = optionalReturnPromiseDays(defectiveResolutionDays)),
        listOfNotNull(base, pack), conversions, product, variantAxes.map { it.selection() },
        containerDeposit = if (containerDepositEnabled) requireNotNull(containerDeposit()) else null)
            .also { it.validatePublicationInput() }
    }
}

/** Empty is unspecified; signs, spaces, leading zeroes and overflow never become a day value. */
internal fun optionalReturnPromiseDays(content: String): Int? {
    if (content.isEmpty()) return null
    val normalized = normalizeLocalDigits(content)
    require(normalized.all { it in '0'..'9' }) { "Invalid commercial period" }
    val days = normalized.toIntOrNull()
    require(days != null && days.toString() == normalized) { "Invalid commercial period" }
    return days
}

private fun validOptionalReturnPromiseDays(content: String, minimum: Int, maximum: Int = Int.MAX_VALUE): Boolean =
    try { optionalReturnPromiseDays(content)?.let { it in minimum..maximum } ?: true }
    catch (_: IllegalArgumentException) { false }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompanySkuEditorForm(
    value: CompanySkuEditor,
    companyId: DomainId,
    enabled: Boolean,
    branchCurrency: Currency = value.currency,
    foodWorkflowEnabled: Boolean = true,
    edit: (CompanySkuEditor) -> Unit,
) {
    val language = LocalAppLanguage.current

    // --- SECTION 1: BASICS ---
    HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Wave17IconHeader(
            glyph = Glyph.EDIT,
            title = posText(Res.string.pos_w17_cp_cat_sec_basics_en, Res.string.pos_w17_cp_cat_sec_basics_ar),
            subtitle = posText(Res.string.pos_w17_cp_cat_sec_basics_sub_en, Res.string.pos_w17_cp_cat_sec_basics_sub_ar),
        )
        Wave17ResponsivePair(
            first = {
                CompanyField(posText(Res.string.pos_admin_product_name_english_en, Res.string.pos_admin_product_name_english_ar), value.englishName, 160, enabled) { edit(value.copy(englishName = it)) }
            },
            second = {
                CompanyField(posText(Res.string.pos_admin_product_name_arabic_optional_en, Res.string.pos_admin_product_name_arabic_optional_ar), value.arabicName, 160, enabled) { edit(value.copy(arabicName = it)) }
            },
        )
        Wave17ResponsivePair(
            first = {
                CompanyField(posText(Res.string.pos_admin_sku_code_e_g_water01_en, Res.string.pos_admin_sku_code_e_g_water01_ar), value.code, 96, enabled) { edit(value.copy(code = it)) }
            },
            second = {
                OutlinedTextField(
                    value.barcodes,
                    { if (it.length <= 4127) edit(value.copy(barcodes = it)) },
                    label = { Text(posText(Res.string.pos_admin_barcode_optional_en, Res.string.pos_admin_barcode_optional_ar)) },
                    enabled = enabled,
                    shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 1,
                    maxLines = 3,
                )
            },
        )
        if (value.template == CompanySkuTemplate.RETAIL) {
            CompanyCheck(posText(Res.string.pos_admin_available_for_purchasing_restocking_en, Res.string.pos_admin_available_for_purchasing_restocking_ar), value.canPurchase, enabled) { edit(value.copy(canPurchase = it)) }
        }
    }

    // --- SECTION 2: PRICING & UNITS ---
    HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Wave17IconHeader(
            glyph = Glyph.WALLET,
            title = posText(Res.string.pos_w17_cp_cat_sec_pricing_en, Res.string.pos_w17_cp_cat_sec_pricing_ar),
            subtitle = posText(Res.string.pos_w17_cp_cat_sec_pricing_sub_en, Res.string.pos_w17_cp_cat_sec_pricing_sub_ar),
        )
        Wave17ResponsivePair(
            first = {
                PosMoneyField(
                    value = value.price,
                    onValueChange = { if (it.length <= 64) edit(value.copy(price = it)) },
                    label = posText(
                        Res.string.pos_r2_currency_selling_price_en,
                        Res.string.pos_r2_currency_selling_price_ar,
                        language.currencyLabel(branchCurrency),
                    ),
                    currency = branchCurrency,
                    enabled = enabled,
                )
            },
            second = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(posText(Res.string.pos_admin_tax_en, Res.string.pos_admin_tax_ar), style = MaterialTheme.typography.labelMedium, color = Muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosChip(
                            selected = value.taxPercent == "14" && value.inclusion == LocalCompanyPriceTaxInclusion.INCLUDED,
                            enabled = enabled,
                            onClick = { edit(value.copy(taxCategory = "VAT_STANDARD", taxPercent = "14", inclusion = LocalCompanyPriceTaxInclusion.INCLUDED, taxConfirmed = false)) },
                            label = posText(Res.string.pos_admin_s_14_vat_included_en, Res.string.pos_admin_s_14_vat_included_ar),
                        )
                        PosChip(
                            selected = value.taxPercent == "14" && value.inclusion == LocalCompanyPriceTaxInclusion.EXCLUDED,
                            enabled = enabled,
                            onClick = { edit(value.copy(taxCategory = "VAT_STANDARD", taxPercent = "14", inclusion = LocalCompanyPriceTaxInclusion.EXCLUDED, taxConfirmed = false)) },
                            label = posText(Res.string.pos_admin_s_14_vat_added_en, Res.string.pos_admin_s_14_vat_added_ar),
                        )
                        PosChip(
                            selected = value.taxPercent == "0" && value.inclusion == LocalCompanyPriceTaxInclusion.INCLUDED,
                            enabled = enabled,
                            onClick = { edit(value.copy(taxCategory = "EXEMPT", taxPercent = "0", inclusion = LocalCompanyPriceTaxInclusion.INCLUDED, taxConfirmed = false)) },
                            label = posText(Res.string.pos_admin_s_0_tax_exempt_en, Res.string.pos_admin_s_0_tax_exempt_ar),
                        )
                    }
                }
            },
        )
        Text(posText(Res.string.pos_admin_sold_by_unit_en, Res.string.pos_admin_sold_by_unit_ar), style = MaterialTheme.typography.labelMedium, color = Muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PosChip(
                selected = value.baseUnitCode == "EA" && value.unitDimension == UnitDimension.COUNT && value.quantityScale == 0,
                enabled = enabled,
                onClick = {
                    val unitId = canonicalStandardUnitId(companyId, "EA")
                    edit(value.copy(baseUnitId = unitId, baseUnitIdentity = unitId.value, baseUnitCode = "EA", unitDimension = UnitDimension.COUNT, baseMaximumScale = 0, quantityScale = 0))
                },
                label = posText(Res.string.pos_admin_piece_each_en, Res.string.pos_admin_piece_each_ar),
            )
            PosChip(
                selected = value.baseUnitCode == "KG" && value.unitDimension == UnitDimension.MASS,
                enabled = enabled && value.tracking != LocalCompanyStockTracking.SERIAL && !value.containerDepositEnabled,
                onClick = {
                    val unitId = canonicalStandardUnitId(companyId, "KG")
                    edit(value.copy(baseUnitId = unitId, baseUnitIdentity = unitId.value, baseUnitCode = "KG", unitDimension = UnitDimension.MASS, baseMaximumScale = 3, quantityScale = 3))
                },
                label = posText(Res.string.pos_admin_kilogram_kg_en, Res.string.pos_admin_kilogram_kg_ar),
            )
            PosChip(
                selected = value.baseUnitCode == "L" && value.unitDimension == UnitDimension.VOLUME,
                enabled = enabled && value.tracking != LocalCompanyStockTracking.SERIAL && !value.containerDepositEnabled,
                onClick = {
                    val unitId = canonicalStandardUnitId(companyId, "L")
                    edit(value.copy(baseUnitId = unitId, baseUnitIdentity = unitId.value, baseUnitCode = "L", unitDimension = UnitDimension.VOLUME, baseMaximumScale = 3, quantityScale = 3))
                },
                label = posText(Res.string.pos_admin_liter_l_en, Res.string.pos_admin_liter_l_ar),
            )
            listOf(
                Triple("G", UnitDimension.MASS, Res.string.pos_w12_b3_unit_gram_en to Res.string.pos_w12_b3_unit_gram_ar),
                Triple("ML", UnitDimension.VOLUME, Res.string.pos_w12_b3_unit_ml_en to Res.string.pos_w12_b3_unit_ml_ar),
                Triple("BOX", UnitDimension.COUNT, Res.string.pos_w12_b3_unit_box_en to Res.string.pos_w12_b3_unit_box_ar),
                Triple("PACK", UnitDimension.COUNT, Res.string.pos_w12_b3_unit_pack_en to Res.string.pos_w12_b3_unit_pack_ar),
            ).forEach { (code, dimension, labelRes) ->
                val count = dimension == UnitDimension.COUNT
                PosChip(
                    selected = value.baseUnitCode == code && value.unitDimension == dimension,
                    enabled = enabled && (count || value.tracking != LocalCompanyStockTracking.SERIAL && !value.containerDepositEnabled),
                    onClick = {
                        val id = canonicalStandardUnitId(companyId, code)
                        val scale = if (count) 0 else 3
                        edit(value.copy(
                            baseUnitId = id, baseUnitIdentity = id.value, baseUnitCode = code,
                            unitDimension = dimension, baseMaximumScale = scale, quantityScale = scale,
                        ))
                    },
                    label = posText(labelRes.first, labelRes.second),
                )
            }
        }
        CompanyCheck(posText(Res.string.pos_admin_i_confirm_the_tax_rate_and_price_inc_en, Res.string.pos_admin_i_confirm_the_tax_rate_and_price_inc_ar), value.taxConfirmed, enabled) { edit(value.copy(taxConfirmed = it)) }
    }

    // --- SECTION 3: TRACKING & OPTIONS (COLLAPSED BY DEFAULT FOR EVERYDAY RETAIL, AUTO-EXPANDED FOR PACK/UNIT AUTHORING) ---
    val initiallyAdvanced = remember(value.publicationId) {
        value.packEnabled ||
            value.baseUnitIdentity != value.baseUnitId.value ||
            value.baseUnitCode.isBlank() ||
            value.unitDimension == null ||
            value.baseMaximumScale == null ||
            value.defineProduct ||
            value.variantAxes.isNotEmpty() ||
            value.returnPromiseEnabled ||
            value.containerDepositEnabled
    }
    val advancedActive = initiallyAdvanced || value.packEnabled
    ExpandableDetailsSection(
        title = posText(Res.string.pos_w17_cp_cat_sec_tracking_en, Res.string.pos_w17_cp_cat_sec_tracking_ar),
        subtitle = posText(Res.string.pos_w17_cp_cat_sec_tracking_sub_en, Res.string.pos_w17_cp_cat_sec_tracking_sub_ar),
        initiallyExpanded = advancedActive,
    ) {
        val visibleTemplates = remember(foodWorkflowEnabled, value.template) {
            if (foodWorkflowEnabled) CompanySkuTemplate.entries
            else CompanySkuTemplate.entries.filter { it == CompanySkuTemplate.RETAIL || it == value.template }
        }
        if (visibleTemplates.size > 1) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                visibleTemplates.forEach { template ->
                    PosChip(
                        selected = value.template == template,
                        onClick = {
                            val nextCanPurchase = when (template) {
                                CompanySkuTemplate.INGREDIENT -> true
                                CompanySkuTemplate.FOOD_OUTPUT -> false
                                CompanySkuTemplate.RETAIL -> value.canPurchase
                            }
                            edit(
                                value.copy(
                                    template = template,
                                    canPurchase = nextCanPurchase,
                                    tracking = if (template == CompanySkuTemplate.FOOD_OUTPUT || template == CompanySkuTemplate.INGREDIENT && value.tracking == LocalCompanyStockTracking.SERIAL)
                                        LocalCompanyStockTracking.QUANTITY else value.tracking,
                                    requiresExpiry = value.requiresExpiry && template != CompanySkuTemplate.FOOD_OUTPUT,
                                ),
                            )
                        },
                        enabled = enabled && (!(value.returnPromiseEnabled || value.containerDepositEnabled) || template == CompanySkuTemplate.RETAIL),
                        label = when (template) {
                            CompanySkuTemplate.RETAIL -> posText(Res.string.pos_admin_retail_stocked_sku_en, Res.string.pos_admin_retail_stocked_sku_ar)
                            CompanySkuTemplate.INGREDIENT -> posText(Res.string.pos_admin_raw_ingredient_en, Res.string.pos_admin_raw_ingredient_ar)
                            CompanySkuTemplate.FOOD_OUTPUT -> posText(Res.string.pos_admin_made_to_order_output_en, Res.string.pos_admin_made_to_order_output_ar)
                        },
                    )
                }
            }
        }
        val showBaseUnitSupport = remember(value.publicationId) {
            value.packEnabled || value.baseUnitIdentity != value.baseUnitId.value || value.baseUnitCode.isBlank()
        }
        val unitRefsInline = showBaseUnitSupport || value.packEnabled
        HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                posText(Res.string.pos_w18_cp_unit_refs_toggle_en, Res.string.pos_w18_cp_unit_refs_toggle_ar),
                style = MaterialTheme.typography.labelLarge,
                color = Muted,
                modifier = Modifier.weight(1f),
            )
            Wave18InfoDetailsButton(
                title = posText(Res.string.pos_w18_cp_manual_ids_btn_en, Res.string.pos_w18_cp_manual_ids_btn_ar),
                subtitle = posText(Res.string.pos_w18_cp_manual_ids_sub_en, Res.string.pos_w18_cp_manual_ids_sub_ar),
                entries = listOf(
                    PosTechnicalDetailEntry(posText(Res.string.pos_admin_draft_publication_id_en, Res.string.pos_admin_draft_publication_id_ar), value.publicationId.value),
                    PosTechnicalDetailEntry(posText(Res.string.pos_admin_exact_base_unit_identity_lowercase_u_en, Res.string.pos_admin_exact_base_unit_identity_lowercase_u_ar), value.baseUnitIdentity),
                    PosTechnicalDetailEntry(posText(Res.string.pos_admin_shared_product_identity_uuid_en, Res.string.pos_admin_shared_product_identity_uuid_ar), value.productIdentity),
                ),
                extraContent = if (!unitRefsInline) {
                    {
                        CompanyField(
                            posText(Res.string.pos_admin_exact_base_unit_identity_lowercase_u_en, Res.string.pos_admin_exact_base_unit_identity_lowercase_u_ar),
                            value.baseUnitIdentity,
                            36,
                            enabled,
                        ) { edit(value.copy(baseUnitIdentity = it)) }
                        CompanyField(
                            posText(Res.string.pos_admin_exact_base_unit_code_en, Res.string.pos_admin_exact_base_unit_code_ar),
                            value.baseUnitCode,
                            256,
                            enabled,
                        ) { edit(value.copy(baseUnitCode = it)) }
                        CompanyField(
                            posText(Res.string.pos_admin_shared_product_identity_uuid_en, Res.string.pos_admin_shared_product_identity_uuid_ar),
                            value.productIdentity,
                            36,
                            enabled,
                        ) { edit(value.copy(productIdentity = it)) }
                    }
                } else null,
            )
        }
        if (unitRefsInline) {
            Wave17ResponsivePair(
                first = {
                    CompanyField(posText(Res.string.pos_admin_exact_base_unit_identity_lowercase_u_en, Res.string.pos_admin_exact_base_unit_identity_lowercase_u_ar),
                        value.baseUnitIdentity, 36, enabled) { edit(value.copy(baseUnitIdentity = it)) }
                },
                second = {
                    CompanyField(posText(Res.string.pos_admin_exact_base_unit_code_en, Res.string.pos_admin_exact_base_unit_code_ar), value.baseUnitCode, 256, enabled) { edit(value.copy(baseUnitCode = it)) }
                },
            )
        }
        Text(posText(Res.string.pos_admin_explicit_unit_dimension_en, Res.string.pos_admin_explicit_unit_dimension_ar), style = MaterialTheme.typography.labelMedium, color = Muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            UnitDimension.entries.forEach { dimension ->
                PosChip(
                    selected = value.unitDimension == dimension,
                    onClick = { edit(value.copy(unitDimension = dimension)) },
                    enabled = enabled && (!(value.tracking == LocalCompanyStockTracking.SERIAL || value.containerDepositEnabled) ||
                        dimension == UnitDimension.COUNT),
                    label = unitDimensionText(dimension, language),
                )
            }
        }
        Text(posText(Res.string.pos_admin_base_unit_maximum_decimal_precision_en, Res.string.pos_admin_base_unit_maximum_decimal_precision_ar), style = MaterialTheme.typography.labelMedium, color = Muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (0..6).forEach { scale ->
                PosChip(
                    selected = value.baseMaximumScale == scale,
                    onClick = { edit(value.copy(baseMaximumScale = scale)) },
                    enabled = enabled && scale >= value.quantityScale,
                    label = language.digits(scale.toString()),
                    modifier = if (language == AppLanguage.ARABIC && initiallyAdvanced) {
                        Modifier.semantics { text = AnnotatedString(scale.toString()) }
                    } else {
                        Modifier
                    },
                )
            }
        }
        CompanyCheck(posText(Res.string.pos_admin_add_a_same_dimension_pack_source_con_en, Res.string.pos_admin_add_a_same_dimension_pack_source_con_ar),
            value.packEnabled, enabled) { enabledPack ->
            edit(
                value.copy(
                    packEnabled = enabledPack,
                    packUnitIdentity = value.packUnitIdentity.ifBlank { DomainId.random().value },
                    conversionIdentity = value.conversionIdentity.ifBlank { DomainId.random().value },
                ),
            )
        }
        if (value.packEnabled) {
            var manualPackRefsOpen by remember(value.publicationId) { mutableStateOf(false) }
            val packRefsVisible = initiallyAdvanced || manualPackRefsOpen
            HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Wave17ResponsivePair(
                    first = {
                        CompanyField(posText(Res.string.pos_admin_exact_source_unit_code_en, Res.string.pos_admin_exact_source_unit_code_ar), value.packUnitCode, 256, enabled) { edit(value.copy(packUnitCode = it)) }
                    },
                    second = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(posText(Res.string.pos_admin_source_unit_maximum_decimal_precisio_en, Res.string.pos_admin_source_unit_maximum_decimal_precisio_ar), style = MaterialTheme.typography.labelMedium, color = Muted)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                (0..6).forEach { scale ->
                                    PosChip(
                                        selected = value.packMaximumScale == scale,
                                        onClick = { edit(value.copy(packMaximumScale = scale)) },
                                        enabled = enabled,
                                        label = language.digits(scale.toString()),
                                        modifier = if (language == AppLanguage.ARABIC && initiallyAdvanced) {
                                            Modifier.semantics { text = AnnotatedString(scale.toString()) }
                                        } else {
                                            Modifier
                                        },
                                    )
                                }
                            }
                        }
                    },
                )
                Wave17ResponsivePair(
                    first = {
                        CompanyField(posText(Res.string.pos_admin_base_units_per_source_unit_positive_en, Res.string.pos_admin_base_units_per_source_unit_positive_ar),
                            value.conversionNumerator, 19, enabled, number = true) { edit(value.copy(conversionNumerator = it)) }
                    },
                    second = {
                        CompanyField(posText(Res.string.pos_admin_positive_integer_denominator_en, Res.string.pos_admin_positive_integer_denominator_ar),
                            value.conversionDenominator, 19, enabled, number = true) { edit(value.copy(conversionDenominator = it)) }
                    },
                )
                if (!initiallyAdvanced) {
                    PosChip(
                        selected = manualPackRefsOpen,
                        onClick = { manualPackRefsOpen = !manualPackRefsOpen },
                        enabled = enabled,
                        label = posText(Res.string.pos_w18_cp_pack_refs_toggle_en, Res.string.pos_w18_cp_pack_refs_toggle_ar),
                    )
                }
                if (packRefsVisible) {
                    Wave17ResponsivePair(
                        first = {
                            CompanyField(posText(Res.string.pos_admin_exact_source_unit_identity_different_en, Res.string.pos_admin_exact_source_unit_identity_different_ar),
                                value.packUnitIdentity, 36, enabled) { edit(value.copy(packUnitIdentity = it)) }
                        },
                        second = {
                            CompanyField(posText(Res.string.pos_admin_exact_conversion_identity_new_versio_en, Res.string.pos_admin_exact_conversion_identity_new_versio_ar),
                                value.conversionIdentity, 36, enabled) { edit(value.copy(conversionIdentity = it)) }
                        },
                    )
                }
            }
        }
        Wave17ResponsivePair(
            first = {
                CompanyField(posText(Res.string.pos_admin_custom_tax_category_en, Res.string.pos_admin_custom_tax_category_ar), value.taxCategory, 128, enabled) { edit(value.copy(taxCategory = it, taxConfirmed = false)) }
            },
            second = {
                PosPercentField(
                    value = value.taxPercent,
                    onValueChange = { if (it.length <= 64) edit(value.copy(taxPercent = it, taxConfirmed = false)) },
                    label = posText(Res.string.pos_admin_custom_tax_percentage_en, Res.string.pos_admin_custom_tax_percentage_ar),
                    enabled = enabled,
                    showPresets = false,
                )
            },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PosChip(
                selected = value.inclusion == LocalCompanyPriceTaxInclusion.INCLUDED,
                onClick = { edit(value.copy(inclusion = LocalCompanyPriceTaxInclusion.INCLUDED, taxConfirmed = false)) },
                enabled = enabled,
                label = posText(Res.string.pos_admin_price_includes_tax_en, Res.string.pos_admin_price_includes_tax_ar),
            )
            PosChip(
                selected = value.inclusion == LocalCompanyPriceTaxInclusion.EXCLUDED,
                onClick = { edit(value.copy(inclusion = LocalCompanyPriceTaxInclusion.EXCLUDED, taxConfirmed = false)) },
                enabled = enabled,
                label = posText(Res.string.pos_admin_price_excludes_tax_en, Res.string.pos_admin_price_excludes_tax_ar),
            )
        }
        Text(posText(Res.string.pos_admin_stock_tracking_en, Res.string.pos_admin_stock_tracking_ar), style = MaterialTheme.typography.labelMedium, color = Muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LocalCompanyStockTracking.entries.forEach { tracking ->
                PosChip(
                    selected = value.tracking == tracking,
                    onClick = { edit(value.copy(tracking = tracking, requiresExpiry = value.requiresExpiry && tracking == LocalCompanyStockTracking.LOT)) },
                    enabled = enabled && (!value.containerDepositEnabled || tracking == LocalCompanyStockTracking.QUANTITY) &&
                        (tracking != LocalCompanyStockTracking.SERIAL || value.quantityScale == 0) && when (value.template) {
                        CompanySkuTemplate.RETAIL -> true
                        CompanySkuTemplate.INGREDIENT -> tracking != LocalCompanyStockTracking.SERIAL
                        CompanySkuTemplate.FOOD_OUTPUT -> tracking == LocalCompanyStockTracking.QUANTITY
                    },
                    label = when (tracking) {
                        LocalCompanyStockTracking.QUANTITY -> posText(Res.string.pos_admin_quantity_en, Res.string.pos_admin_quantity_ar)
                        LocalCompanyStockTracking.LOT -> posText(Res.string.pos_admin_lot_batch_en, Res.string.pos_admin_lot_batch_ar)
                        LocalCompanyStockTracking.SERIAL -> posText(Res.string.pos_admin_serial_number_en, Res.string.pos_admin_serial_number_ar)
                    },
                )
            }
        }
        if (value.tracking == LocalCompanyStockTracking.LOT) {
            CompanyCheck(posText(Res.string.pos_admin_require_expiry_for_every_received_lo_en, Res.string.pos_admin_require_expiry_for_every_received_lo_ar),
                value.requiresExpiry, enabled) { edit(value.copy(requiresExpiry = it)) }
        }
        Text(posText(Res.string.pos_admin_decimal_places_0_whole_units_en, Res.string.pos_admin_decimal_places_0_whole_units_ar), style = MaterialTheme.typography.labelMedium, color = Muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (0..6).forEach { scale ->
                PosChip(
                    selected = value.quantityScale == scale,
                    onClick = { edit(value.copy(quantityScale = scale)) },
                    enabled = enabled && value.baseMaximumScale?.let { scale <= it } == true &&
                        (!(value.tracking == LocalCompanyStockTracking.SERIAL || value.containerDepositEnabled) || scale == 0),
                    label = language.digits(scale.toString()),
                )
            }
        }
        CompanyCheck(posText(Res.string.pos_admin_edit_shared_product_metadata_categor_en, Res.string.pos_admin_edit_shared_product_metadata_categor_ar),
            value.defineProduct, enabled) { edit(value.copy(defineProduct = it)) }
        if (value.defineProduct) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    posText(Res.string.pos_w18_cp_manual_ids_btn_en, Res.string.pos_w18_cp_manual_ids_btn_ar),
                    style = MaterialTheme.typography.labelLarge,
                    color = Muted,
                    modifier = Modifier.weight(1f),
                )
                Wave18InfoDetailsButton(
                    title = posText(Res.string.pos_w18_cp_manual_ids_btn_en, Res.string.pos_w18_cp_manual_ids_btn_ar),
                    subtitle = posText(Res.string.pos_w18_cp_manual_ids_sub_en, Res.string.pos_w18_cp_manual_ids_sub_ar),
                    entries = listOf(
                        PosTechnicalDetailEntry(posText(Res.string.pos_admin_shared_product_identity_uuid_en, Res.string.pos_admin_shared_product_identity_uuid_ar), value.productIdentity),
                    ),
                    extraContent = {
                        CompanyField(
                            posText(Res.string.pos_admin_shared_product_identity_uuid_en, Res.string.pos_admin_shared_product_identity_uuid_ar),
                            value.productIdentity,
                            36,
                            enabled,
                        ) { edit(value.copy(productIdentity = it)) }
                        OutlinedTextField(
                            value.productCategories,
                            { if (it.length <= 1183) edit(value.copy(productCategories = it)) },
                            label = { Text(posText(Res.string.pos_w18_cp_category_refs_label_en, Res.string.pos_w18_cp_category_refs_label_ar)) },
                            enabled = enabled,
                            shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 2,
                            maxLines = 4,
                        )
                    },
                )
            }
            Wave17ResponsivePair(
                first = {
                    CompanyField(posText(Res.string.pos_admin_product_english_name_en, Res.string.pos_admin_product_english_name_ar), value.productEnglishName, 160, enabled) { edit(value.copy(productEnglishName = it)) }
                },
                second = {
                    CompanyField(posText(Res.string.pos_admin_product_arabic_name_en, Res.string.pos_admin_product_arabic_name_ar), value.productArabicName, 160, enabled) { edit(value.copy(productArabicName = it)) }
                },
            )
        }
        value.variantAxes.forEachIndexed { index, axis ->
            HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                fun update(changed: CompanyVariantAxisEditor) = edit(value.copy(variantAxes = value.variantAxes.mapIndexed { i, old -> if (i == index) changed else old }))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        posResolvedText(language, Res.string.pos_admin_variant_axis_en, Res.string.pos_admin_variant_axis_ar, index + 1),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    Wave18InfoDetailsButton(
                        title = posText(Res.string.pos_w18_cp_manual_ids_btn_en, Res.string.pos_w18_cp_manual_ids_btn_ar),
                        subtitle = posText(Res.string.pos_w18_cp_manual_ids_sub_en, Res.string.pos_w18_cp_manual_ids_sub_ar),
                        entries = listOf(
                            PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_admin_axis_identity_en, Res.string.pos_admin_axis_identity_ar), axis.identity),
                        ),
                        extraContent = {
                            CompanyField(posResolvedText(language, Res.string.pos_admin_axis_identity_en, Res.string.pos_admin_axis_identity_ar), axis.identity, 36, enabled) { update(axis.copy(identity = it)) }
                        },
                    )
                }
                CompanyField(posResolvedText(language, Res.string.pos_admin_axis_code_e_g_size_or_color_en, Res.string.pos_admin_axis_code_e_g_size_or_color_ar), axis.code, 256, enabled) { update(axis.copy(code = it)) }
                OutlinedTextField(
                    axis.values,
                    { if (it.length <= LocalCompanyProductDraftProfile.MAX_AXIS_VALUES * 257 - 1)
                        update(axis.copy(values = it, selected = axis.selected.takeIf { selected -> selected in it.lines() } ?: "")) },
                    label = { Text(posText(Res.string.pos_admin_values_one_per_line_en, Res.string.pos_admin_values_one_per_line_ar)) },
                    enabled = enabled,
                    shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 5,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    axis.values.lines().filter { it.isNotEmpty() }.take(LocalCompanyProductDraftProfile.MAX_AXIS_VALUES).forEach { choice ->
                        PosChip(
                            selected = axis.selected == choice,
                            onClick = { update(axis.copy(selected = choice)) },
                            enabled = enabled,
                            label = choice,
                        )
                    }
                }
                PosSecondaryButton(
                    text = posResolvedText(language, Res.string.pos_admin_remove_axis_en, Res.string.pos_admin_remove_axis_ar),
                    glyph = Glyph.TRASH,
                    onClick = { edit(value.copy(variantAxes = value.variantAxes.filterIndexed { i, _ -> i != index })) },
                    enabled = enabled,
                )
            }
        }
        PosSecondaryButton(
            text = posText(Res.string.pos_admin_add_variant_axis_en, Res.string.pos_admin_add_variant_axis_ar),
            glyph = Glyph.PLUS,
            onClick = { edit(value.copy(variantAxes = value.variantAxes + CompanyVariantAxisEditor())) },
            enabled = enabled && value.variantAxes.size < 16,
        )
        if (value.defineProduct) {
            CompanyCheck(posText(Res.string.pos_admin_declare_allowed_variant_combinations_en, Res.string.pos_admin_declare_allowed_variant_combinations_ar),
                value.declareAllowedVariantCombinations, enabled) { edit(value.copy(declareAllowedVariantCombinations = it)) }
            if (value.declareAllowedVariantCombinations) {
                val selectedCombination = value.selectedVariantCombination()
                PosSecondaryButton(
                    text = posText(Res.string.pos_admin_add_selected_allowed_combination_en, Res.string.pos_admin_add_selected_allowed_combination_ar),
                    glyph = Glyph.PLUS,
                    onClick = {
                        selectedCombination?.let { row ->
                            edit(value.copy(allowedVariantCombinations = value.allowedVariantCombinations + listOf(row.toList())))
                        }
                    },
                    enabled = enabled && selectedCombination != null &&
                        value.allowedVariantCombinations.size < LocalCompanyProductDraftProfile.MAX_ALLOWED_VARIANT_COMBINATIONS &&
                        value.allowedVariantCombinations.none { row -> row.associate { it.axisId to it.value } == selectedCombination.associate { it.axisId to it.value } },
                )
                value.allowedVariantCombinations.forEachIndexed { index, row ->
                    val resolvedChoices = row.mapIndexed { choiceIdx, choice ->
                        val axisLabel = value.variantAxes
                            .firstOrNull { it.identity == choice.axisId.value }
                            ?.code?.trim()?.takeIf { it.isNotEmpty() }
                            ?: posResolvedText(
                                language,
                                Res.string.pos_w18_cp_variant_axis_fallback_en,
                                Res.string.pos_w18_cp_variant_axis_fallback_ar,
                                language.digits((choiceIdx + 1).toString()),
                            )
                        Triple(axisLabel, choice.value.original, choice.axisId.value)
                    }
                    val comboTitle = posResolvedText(language, Res.string.pos_admin_allowed_combination_en, Res.string.pos_admin_allowed_combination_ar, index + 1)
                    HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(comboTitle, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            if (resolvedChoices.isNotEmpty()) {
                                Wave18InfoDetailsButton(
                                    title = comboTitle,
                                    entries = resolvedChoices.map { (axisLabel, choiceValue, axisId) ->
                                        PosTechnicalDetailEntry(label = "$axisLabel · $choiceValue", value = axisId)
                                    },
                                )
                            }
                        }
                        if (row.isEmpty()) Text(posResolvedText(language, Res.string.pos_admin_simple_product_no_variant_axes_en, Res.string.pos_admin_simple_product_no_variant_axes_ar))
                        resolvedChoices.forEach { (axisLabel, choiceValue, _) ->
                            Wave17SummaryRow(label = axisLabel, value = choiceValue)
                        }
                        PosSecondaryButton(
                            text = posResolvedText(language, Res.string.pos_admin_remove_combination_en, Res.string.pos_admin_remove_combination_ar),
                            glyph = Glyph.TRASH,
                            onClick = { edit(value.copy(allowedVariantCombinations = value.allowedVariantCombinations.filterIndexed { i, _ -> i != index })) },
                            enabled = enabled,
                        )
                    }
                }
            }
            value.productAttributes.forEachIndexed { index, attribute ->
                fun update(changed: CompanyProductAttributeEditor) = edit(value.copy(productAttributes = value.productAttributes.mapIndexed { i, old -> if (i == index) changed else old }))
                HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CompanyField(posResolvedText(language, Res.string.pos_admin_attribute_key_en, Res.string.pos_admin_attribute_key_ar), attribute.key, 256, enabled) { update(attribute.copy(key = it)) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        CompanyAttributeType.entries.forEach { type ->
                            val typeLabel = when (type) {
                                CompanyAttributeType.TEXT -> posText(Res.string.pos_w18_cp_attr_type_text_en, Res.string.pos_w18_cp_attr_type_text_ar)
                                CompanyAttributeType.DECIMAL -> posText(Res.string.pos_w18_cp_attr_type_decimal_en, Res.string.pos_w18_cp_attr_type_decimal_ar)
                                CompanyAttributeType.FLAG -> posText(Res.string.pos_w18_cp_attr_type_flag_en, Res.string.pos_w18_cp_attr_type_flag_ar)
                            }
                            PosChip(
                                selected = attribute.type == type,
                                onClick = { update(attribute.copy(type = type, value = "")) },
                                enabled = enabled,
                                label = typeLabel,
                            )
                        }
                    }
                    if (attribute.type == CompanyAttributeType.FLAG) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                "true" to posText(Res.string.pos_w18_cp_bool_yes_en, Res.string.pos_w18_cp_bool_yes_ar),
                                "false" to posText(Res.string.pos_w18_cp_bool_no_en, Res.string.pos_w18_cp_bool_no_ar),
                            ).forEach { (flag, flagLabel) ->
                                PosChip(
                                    selected = attribute.value == flag,
                                    onClick = { update(attribute.copy(value = flag)) },
                                    enabled = enabled,
                                    label = flagLabel,
                                )
                            }
                        }
                    } else {
                        CompanyField(posResolvedText(language, Res.string.pos_admin_attribute_value_en, Res.string.pos_admin_attribute_value_ar), attribute.value, 256, enabled,
                            decimal = attribute.type == CompanyAttributeType.DECIMAL) { update(attribute.copy(value = it)) }
                    }
                    PosSecondaryButton(
                        text = posResolvedText(language, Res.string.pos_admin_remove_attribute_en, Res.string.pos_admin_remove_attribute_ar),
                        glyph = Glyph.TRASH,
                        onClick = { edit(value.copy(productAttributes = value.productAttributes.filterIndexed { i, _ -> i != index })) },
                        enabled = enabled,
                    )
                }
            }
            PosSecondaryButton(
                text = posText(Res.string.pos_admin_add_typed_attribute_en, Res.string.pos_admin_add_typed_attribute_ar),
                glyph = Glyph.PLUS,
                onClick = { edit(value.copy(productAttributes = value.productAttributes + CompanyProductAttributeEditor())) },
                enabled = enabled && value.productAttributes.size < 32,
            )
        }
        if (value.template == CompanySkuTemplate.RETAIL) {
            CompanyCheck(posText(Res.string.pos_admin_include_a_refundable_container_depos_en, Res.string.pos_admin_include_a_refundable_container_depos_ar),
                value.containerDepositEnabled, enabled && (value.canAddContainerDeposit || value.containerDepositEnabled)) {
                edit(value.copy(containerDepositEnabled = it))
            }
            if (value.containerDepositEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        posText(Res.string.pos_w18_cp_deposit_refs_title_en, Res.string.pos_w18_cp_deposit_refs_title_ar),
                        style = MaterialTheme.typography.labelLarge,
                        color = Muted,
                        modifier = Modifier.weight(1f),
                    )
                    Wave18InfoDetailsButton(
                        title = posText(Res.string.pos_w18_cp_manual_ids_btn_en, Res.string.pos_w18_cp_manual_ids_btn_ar),
                        subtitle = posText(Res.string.pos_w18_cp_manual_ids_sub_en, Res.string.pos_w18_cp_manual_ids_sub_ar),
                        entries = listOf(
                            PosTechnicalDetailEntry(posText(Res.string.pos_admin_deposit_liability_mapping_uuid_en, Res.string.pos_admin_deposit_liability_mapping_uuid_ar), value.depositLiabilityMappingId),
                            PosTechnicalDetailEntry(posText(Res.string.pos_admin_deposit_tax_category_uuid_en, Res.string.pos_admin_deposit_tax_category_uuid_ar), value.depositTaxCategoryId),
                        ),
                        extraContent = {
                            CompanyField(
                                posText(Res.string.pos_admin_deposit_liability_mapping_uuid_en, Res.string.pos_admin_deposit_liability_mapping_uuid_ar),
                                value.depositLiabilityMappingId,
                                36,
                                enabled,
                            ) { edit(value.copy(depositLiabilityMappingId = it)) }
                            CompanyField(
                                posText(Res.string.pos_admin_deposit_tax_category_uuid_en, Res.string.pos_admin_deposit_tax_category_uuid_ar),
                                value.depositTaxCategoryId,
                                36,
                                enabled,
                            ) { edit(value.copy(depositTaxCategoryId = it)) }
                        },
                    )
                }
                PosMoneyField(
                    value = value.depositAmount,
                    onValueChange = { if (it.length <= 32) edit(value.copy(depositAmount = it)) },
                    label = posText(
                        Res.string.pos_w19_cat_deposit_per_container_en,
                        Res.string.pos_w19_cat_deposit_per_container_ar,
                        language.currencyLabel(branchCurrency),
                    ),
                    currency = branchCurrency,
                    enabled = enabled,
                )
            }
            CompanyCheck(posText(Res.string.pos_admin_include_custom_commercial_return_pro_en, Res.string.pos_admin_include_custom_commercial_return_pro_ar),
                value.returnPromiseEnabled, enabled) { edit(value.copy(returnPromiseEnabled = it)) }
            if (value.returnPromiseEnabled) {
                Wave17ResponsivePair(
                    first = {
                        CompanyField(posText(Res.string.pos_admin_return_category_code_en, Res.string.pos_admin_return_category_code_ar), value.returnCategory, 128, enabled) { edit(value.copy(returnCategory = it)) }
                    },
                    second = {
                        CompanyField(posText(Res.string.pos_admin_commercial_policy_revision_en, Res.string.pos_admin_commercial_policy_revision_ar),
                            value.returnPolicyRevision, 19, enabled, number = true) { edit(value.copy(returnPolicyRevision = it)) }
                    },
                )
                Wave17ResponsivePair(
                    first = {
                        CompanyOptionalDaysField(posText(Res.string.pos_admin_change_of_mind_window_days_14_en, Res.string.pos_admin_change_of_mind_window_days_14_ar),
                            value.changeOfMindReceiptWindowDays, enabled, !validOptionalReturnPromiseDays(value.changeOfMindReceiptWindowDays, 14)) {
                            edit(value.copy(changeOfMindReceiptWindowDays = it))
                        }
                    },
                    second = {
                        val defectivePairIncomplete = value.defectiveReceiptWindowDays.isEmpty() != value.defectiveResolutionDays.isEmpty()
                        CompanyOptionalDaysField(posText(Res.string.pos_admin_defective_window_days_30_en, Res.string.pos_admin_defective_window_days_30_ar),
                            value.defectiveReceiptWindowDays, enabled, defectivePairIncomplete || !validOptionalReturnPromiseDays(value.defectiveReceiptWindowDays, 30)) {
                            edit(value.copy(defectiveReceiptWindowDays = it))
                        }
                    },
                )
                val defectivePairIncomplete = value.defectiveReceiptWindowDays.isEmpty() != value.defectiveResolutionDays.isEmpty()
                CompanyOptionalDaysField(posText(Res.string.pos_admin_defective_resolution_days_1_7_en, Res.string.pos_admin_defective_resolution_days_1_7_ar),
                    value.defectiveResolutionDays, enabled, defectivePairIncomplete || !validOptionalReturnPromiseDays(value.defectiveResolutionDays, 1, 7)) {
                    edit(value.copy(defectiveResolutionDays = it))
                }
                Wave17ResponsivePair(
                    first = {
                        OutlinedTextField(
                            value.returnEnglishTerms,
                            { if (it.length <= 4_096) edit(value.copy(returnEnglishTerms = it)) },
                            label = { Text(posText(Res.string.pos_admin_english_return_terms_en, Res.string.pos_admin_english_return_terms_ar)) },
                            enabled = enabled,
                            shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3,
                            maxLines = 8,
                        )
                    },
                    second = {
                        OutlinedTextField(
                            value.returnArabicTerms,
                            { if (it.length <= 4_096) edit(value.copy(returnArabicTerms = it)) },
                            label = { Text(posText(Res.string.pos_admin_arabic_return_terms_en, Res.string.pos_admin_arabic_return_terms_ar)) },
                            enabled = enabled,
                            shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3,
                            maxLines = 8,
                        )
                    },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        posText(Res.string.pos_w18_cp_return_policy_ref_title_en, Res.string.pos_w18_cp_return_policy_ref_title_ar),
                        style = MaterialTheme.typography.labelLarge,
                        color = Muted,
                        modifier = Modifier.weight(1f),
                    )
                    Wave18InfoDetailsButton(
                        title = posText(Res.string.pos_w18_cp_manual_ids_btn_en, Res.string.pos_w18_cp_manual_ids_btn_ar),
                        subtitle = posText(Res.string.pos_w18_cp_manual_ids_sub_en, Res.string.pos_w18_cp_manual_ids_sub_ar),
                        entries = listOf(
                            PosTechnicalDetailEntry(posText(Res.string.pos_admin_commercial_policy_identity_uuid_en, Res.string.pos_admin_commercial_policy_identity_uuid_ar), value.returnPolicyId),
                        ),
                        extraContent = {
                            CompanyField(
                                posText(Res.string.pos_admin_commercial_policy_identity_uuid_en, Res.string.pos_admin_commercial_policy_identity_uuid_ar),
                                value.returnPolicyId,
                                36,
                                enabled,
                            ) { edit(value.copy(returnPolicyId = it)) }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun CompanySkuPreview(
    value: LocalCompanySkuPreview,
    branchCurrency: Currency = Currency.EGP,
) {
    val language = LocalAppLanguage.current
    val yesText = posText(Res.string.pos_w18_cp_bool_yes_en, Res.string.pos_w18_cp_bool_yes_ar)
    val noText = posText(Res.string.pos_w18_cp_bool_no_en, Res.string.pos_w18_cp_bool_no_ar)
    val tracking = when (value.tracking) {
        LocalCompanyStockTracking.QUANTITY -> posText(Res.string.pos_admin_quantity_en, Res.string.pos_admin_quantity_ar)
        LocalCompanyStockTracking.LOT -> posText(Res.string.pos_admin_lot_batch_en, Res.string.pos_admin_lot_batch_ar)
        LocalCompanyStockTracking.SERIAL -> posText(Res.string.pos_admin_serial_number_en, Res.string.pos_admin_serial_number_ar)
    }
    val technicalEntries = buildList {
        add(PosTechnicalDetailEntry(posText(Res.string.pos_admin_publication_en, Res.string.pos_admin_publication_ar), value.publicationId.value))
        add(PosTechnicalDetailEntry(posText(Res.string.pos_admin_sku_product_en, Res.string.pos_admin_sku_product_ar), "${value.skuId.value} / ${value.productId.value}"))
        add(PosTechnicalDetailEntry(posText(Res.string.pos_admin_base_unit_identity_en, Res.string.pos_admin_base_unit_identity_ar), value.baseUnitId.value))
        add(PosTechnicalDetailEntry(posText(Res.string.pos_admin_price_rule_tax_policy_en, Res.string.pos_admin_price_rule_tax_policy_ar), "${value.priceRuleId.value} / ${value.taxPolicyId.value}"))
        value.unitDefinitions.orEmpty().forEach { unit ->
            add(PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_admin_signed_unit_identity_exact_code_en, Res.string.pos_admin_signed_unit_identity_exact_code_ar), "${unit.id.value} / ${unit.code.original}"))
        }
        value.returnPromise?.let { promise ->
            add(PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_admin_policy_revision_category_en, Res.string.pos_admin_policy_revision_category_ar), "${promise.policyId.value} / ${promise.policyRevision.value} / ${promise.categoryCode}"))
        }
        value.containerDeposit?.let { deposit ->
            add(PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_admin_deposit_liability_mapping_en, Res.string.pos_admin_deposit_liability_mapping_ar), deposit.liabilityMappingId.value))
            add(PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_admin_deposit_tax_category_en, Res.string.pos_admin_deposit_tax_category_ar), deposit.taxCategoryId.value))
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${value.englishName} / ${value.arabicName}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (value.conversions.isEmpty()) {
            Wave18InfoDetailsButton(
                title = posText(Res.string.pos_w17_cp_tech_signing_title_en, Res.string.pos_w17_cp_tech_signing_title_ar),
                subtitle = posText(Res.string.pos_w17_cp_tech_signing_sub_en, Res.string.pos_w17_cp_tech_signing_sub_ar),
                entries = technicalEntries,
                extraContent = {
                    value.productDefinition?.let { product ->
                        Text(posResolvedText(language, Res.string.pos_admin_signed_product_revision_en, Res.string.pos_admin_signed_product_revision_ar, product.revision.value, product.definition.englishName, product.definition.arabicName), style = MaterialTheme.typography.bodySmall)
                        product.definition.categoryIds.forEach { IdentifierText(posResolvedText(language, Res.string.pos_admin_product_category_en, Res.string.pos_admin_product_category_ar), it.value) }
                        product.definition.variantAxes.forEach { axis ->
                            IdentifierText(posResolvedText(language, Res.string.pos_admin_product_axis_declared_values_en, Res.string.pos_admin_product_axis_declared_values_ar), "${axis.id.value} / ${axis.code.original} / ${axis.values.joinToString { it.original }}")
                        }
                        product.definition.allowedVariantCombinations?.forEachIndexed { index, row ->
                            Text(posResolvedText(language, Res.string.pos_admin_allowed_combination_en, Res.string.pos_admin_allowed_combination_ar, index + 1), style = MaterialTheme.typography.labelMedium)
                            if (row.isEmpty()) Text(posResolvedText(language, Res.string.pos_admin_simple_product_no_variant_axes_en, Res.string.pos_admin_simple_product_no_variant_axes_ar), style = MaterialTheme.typography.bodySmall)
                            row.forEach { choice ->
                                IdentifierText(posResolvedText(language, Res.string.pos_admin_axis_allowed_value_en, Res.string.pos_admin_axis_allowed_value_ar), "${choice.axisId.value} / ${choice.value.original}")
                            }
                        } ?: Text(posResolvedText(language, Res.string.pos_admin_allowed_combinations_recorded_by_the_en, Res.string.pos_admin_allowed_combinations_recorded_by_the_ar), style = MaterialTheme.typography.bodySmall)
                        product.definition.attributes.forEach { attribute ->
                            val exact = when (val body = attribute.value) {
                                is CatalogAttributeValue.Text -> body.value.original
                                is CatalogAttributeValue.Decimal -> body.value.canonicalString()
                                is CatalogAttributeValue.Flag -> if (body.value) yesText else noText
                            }
                            Text("${attribute.key.original}: $exact", style = MaterialTheme.typography.bodySmall)
                        }
                        value.variantValues.orEmpty().forEach { choice -> IdentifierText(posResolvedText(language, Res.string.pos_admin_selected_variant_en, Res.string.pos_admin_selected_variant_ar), "${choice.axisId.value} / ${choice.value.original}") }
                    } ?: Notice(posText(Res.string.pos_admin_legacy_original_no_signed_product_ve_en, Res.string.pos_admin_legacy_original_no_signed_product_ve_ar), info = true)
                    if (value.unitDefinitions == null) Notice(posText(Res.string.pos_admin_legacy_original_unit_definitions_wer_en, Res.string.pos_admin_legacy_original_unit_definitions_wer_ar), info = true)
                    value.unitDefinitions.orEmpty().forEach { unit ->
                        Text(posResolvedText(language, Res.string.pos_admin_dimension_maximum_precision_en, Res.string.pos_admin_dimension_maximum_precision_ar, unitDimensionText(unit.dimension, language), unit.maximumScale), style = MaterialTheme.typography.bodySmall)
                    }
                },
            )
        }
    }
    val taxInclusionLabel = when (value.taxInclusion) {
        LocalCompanyPriceTaxInclusion.INCLUDED -> posText(Res.string.pos_admin_price_includes_tax_en, Res.string.pos_admin_price_includes_tax_ar)
        LocalCompanyPriceTaxInclusion.EXCLUDED -> posText(Res.string.pos_admin_price_excludes_tax_en, Res.string.pos_admin_price_excludes_tax_ar)
    }
    val fulfillmentLabel = when (value.fulfillment) {
        LocalCompanySkuFulfillment.RETAIL -> posText(Res.string.pos_w12_b3_food_fulfillment_retail_en, Res.string.pos_w12_b3_food_fulfillment_retail_ar)
        LocalCompanySkuFulfillment.MADE_TO_ORDER -> posText(Res.string.pos_w12_b3_food_fulfillment_mto_en, Res.string.pos_w12_b3_food_fulfillment_mto_ar)
    }
    val displayCode = isolateIdentifiersInRtl(value.code, language)
    if (branchCurrency == Currency.EGP) {
        Text(posText(Res.string.pos_admin_code_egp_per_base_unit_purchasable_en, Res.string.pos_admin_code_egp_per_base_unit_purchasable_ar, displayCode, value.unitPriceEgp, if (value.canPurchase) yesText else noText))
    } else {
        Text(posText(Res.string.pos_w19_cat_code_currency_per_base_unit_en, Res.string.pos_w19_cat_code_currency_per_base_unit_ar, displayCode, language.currencyLabel(branchCurrency), value.unitPriceEgp, if (value.canPurchase) yesText else noText))
    }
    Text(posText(Res.string.pos_admin_tax_category_effective_from_master_o_en, Res.string.pos_admin_tax_category_effective_from_master_o_ar, value.taxCategory, value.taxPercent, taxInclusionLabel, formatDisplayDateTime(value.effectiveFrom.canonicalString(), language)))
    if (value.barcodes.isEmpty()) Text(posText(Res.string.pos_admin_barcodes_none_en, Res.string.pos_admin_barcodes_none_ar), style = MaterialTheme.typography.bodySmall, color = Muted)
    else if (value.conversions.isEmpty()) value.barcodes.forEach { ReviewField(posResolvedText(language, Res.string.pos_admin_barcode_en, Res.string.pos_admin_barcode_ar), it, code = false) }
    else value.barcodes.forEach { IdentifierText(posResolvedText(language, Res.string.pos_admin_barcode_en, Res.string.pos_admin_barcode_ar), it) }
    if (value.fulfillment == LocalCompanySkuFulfillment.RETAIL && value.canSell) Text(posText(Res.string.pos_admin_catalog_revision_sku_revision_price_en, Res.string.pos_admin_catalog_revision_sku_revision_price_ar, value.catalogRevision.value, value.skuRevision.value, tracking, value.quantityScale, if (value.requiresExpiry) yesText else noText))
    if (value.fulfillment != LocalCompanySkuFulfillment.RETAIL || !value.canSell) Text(posText(Res.string.pos_admin_catalog_revision_genuinely_signed_sk_en, Res.string.pos_admin_catalog_revision_genuinely_signed_sk_ar, value.catalogRevision.value, value.skuRevision.value, fulfillmentLabel, if (value.canSell) yesText else noText, if (value.canPurchase) yesText else noText, tracking, value.quantityScale, if (value.requiresExpiry) yesText else noText))
    value.returnPromise?.let { promise ->
        Text(posResolvedText(language, Res.string.pos_admin_exact_company_commercial_return_prom_en, Res.string.pos_admin_exact_company_commercial_return_prom_ar),
            style = MaterialTheme.typography.titleSmall)
        if (promise.englishTerms.isNotEmpty()) Text(promise.englishTerms)
        if (promise.arabicTerms.isNotEmpty()) Text(promise.arabicTerms)
        val changeOfMindVal = promise.changeOfMindReceiptWindowDays?.let { language.digits(it.toString()) }
            ?: posResolvedText(language, Res.string.pos_admin_unspecified_en, Res.string.pos_admin_unspecified_ar)
        val defectiveReceiptVal = promise.defectiveReceiptWindowDays?.let { language.digits(it.toString()) }
            ?: posResolvedText(language, Res.string.pos_admin_unspecified_en, Res.string.pos_admin_unspecified_ar)
        val defectiveResolutionVal = promise.defectiveResolutionDays?.let { language.digits(it.toString()) }
            ?: posResolvedText(language, Res.string.pos_admin_unspecified_en, Res.string.pos_admin_unspecified_ar)
        if (value.conversions.isEmpty()) {
            ReviewField(posResolvedText(language, Res.string.pos_admin_change_of_mind_receipt_window_days_en, Res.string.pos_admin_change_of_mind_receipt_window_days_ar), changeOfMindVal, code = false)
            ReviewField(posResolvedText(language, Res.string.pos_admin_defective_goods_receipt_window_days_en, Res.string.pos_admin_defective_goods_receipt_window_days_ar), defectiveReceiptVal, code = false)
            ReviewField(posResolvedText(language, Res.string.pos_admin_defective_goods_resolution_days_en, Res.string.pos_admin_defective_goods_resolution_days_ar), defectiveResolutionVal, code = false)
        } else {
            IdentifierText(posResolvedText(language, Res.string.pos_admin_change_of_mind_receipt_window_days_en, Res.string.pos_admin_change_of_mind_receipt_window_days_ar),
                promise.changeOfMindReceiptWindowDays?.toString() ?: posResolvedText(language, Res.string.pos_admin_unspecified_en, Res.string.pos_admin_unspecified_ar))
            IdentifierText(posResolvedText(language, Res.string.pos_admin_defective_goods_receipt_window_days_en, Res.string.pos_admin_defective_goods_receipt_window_days_ar),
                promise.defectiveReceiptWindowDays?.toString() ?: posResolvedText(language, Res.string.pos_admin_unspecified_en, Res.string.pos_admin_unspecified_ar))
            IdentifierText(posResolvedText(language, Res.string.pos_admin_defective_goods_resolution_days_en, Res.string.pos_admin_defective_goods_resolution_days_ar),
                promise.defectiveResolutionDays?.toString() ?: posResolvedText(language, Res.string.pos_admin_unspecified_en, Res.string.pos_admin_unspecified_ar))
        }
        Notice(posResolvedText(language, Res.string.pos_admin_these_exact_terms_are_signed_with_th_en, Res.string.pos_admin_these_exact_terms_are_signed_with_th_ar), info = true)
    }
    value.containerDeposit?.let { deposit ->
        Text(posResolvedText(language, Res.string.pos_admin_refundable_container_deposit_en, Res.string.pos_admin_refundable_container_deposit_ar), style = MaterialTheme.typography.titleSmall)
        Text(posResolvedText(language, Res.string.pos_admin_per_container_en, Res.string.pos_admin_per_container_ar, language.money(deposit.amountPerContainer)))
    }
    // Preserve exact unit, conversion, and identity details inline when pack conversions are present (CatalogUnitAuthoringRenderedSlicesTest).
    if (value.conversions.isNotEmpty()) {
        HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
        value.productDefinition?.let { product ->
            Text(posResolvedText(language, Res.string.pos_admin_signed_product_revision_en, Res.string.pos_admin_signed_product_revision_ar, product.revision.value, product.definition.englishName, product.definition.arabicName))
            product.definition.categoryIds.forEach { IdentifierText(posResolvedText(language, Res.string.pos_admin_product_category_en, Res.string.pos_admin_product_category_ar), it.value) }
            product.definition.variantAxes.forEach { axis ->
                IdentifierText(posResolvedText(language, Res.string.pos_admin_product_axis_declared_values_en, Res.string.pos_admin_product_axis_declared_values_ar), "${axis.id.value} / ${axis.code.original} / ${axis.values.joinToString { it.original }}")
            }
            product.definition.allowedVariantCombinations?.forEachIndexed { index, row ->
                Text(posResolvedText(language, Res.string.pos_admin_allowed_combination_en, Res.string.pos_admin_allowed_combination_ar, index + 1))
                if (row.isEmpty()) Text(posResolvedText(language, Res.string.pos_admin_simple_product_no_variant_axes_en, Res.string.pos_admin_simple_product_no_variant_axes_ar))
                row.forEach { choice -> IdentifierText(posResolvedText(language, Res.string.pos_admin_axis_allowed_value_en, Res.string.pos_admin_axis_allowed_value_ar),
                    "${choice.axisId.value} / ${choice.value.original}") }
            } ?: Text(posResolvedText(language, Res.string.pos_admin_allowed_combinations_recorded_by_the_en, Res.string.pos_admin_allowed_combinations_recorded_by_the_ar))
            product.definition.attributes.forEach { attribute ->
                val exact = when (val body = attribute.value) {
                    is CatalogAttributeValue.Text -> body.value.original
                    is CatalogAttributeValue.Decimal -> body.value.canonicalString()
                    is CatalogAttributeValue.Flag -> if (body.value) yesText else noText
                }
                Text("${attribute.key.original}: $exact")
            }
            value.variantValues.orEmpty().forEach { choice -> IdentifierText(posResolvedText(language, Res.string.pos_admin_selected_variant_en, Res.string.pos_admin_selected_variant_ar), "${choice.axisId.value} / ${choice.value.original}") }
        } ?: Notice(posText(Res.string.pos_admin_legacy_original_no_signed_product_ve_en, Res.string.pos_admin_legacy_original_no_signed_product_ve_ar), info = true)
        if (value.unitDefinitions == null) Notice(posText(Res.string.pos_admin_legacy_original_unit_definitions_wer_en, Res.string.pos_admin_legacy_original_unit_definitions_wer_ar), info = true)
        value.unitDefinitions.orEmpty().forEach { unit ->
            IdentifierText(posResolvedText(language, Res.string.pos_admin_signed_unit_identity_exact_code_en, Res.string.pos_admin_signed_unit_identity_exact_code_ar), "${unit.id.value} / ${unit.code.original}")
            Text(posResolvedText(language, Res.string.pos_admin_dimension_maximum_precision_en, Res.string.pos_admin_dimension_maximum_precision_ar, unitDimensionText(unit.dimension, language), unit.maximumScale))
        }
        value.conversions.forEach { conversion ->
            IdentifierText(posResolvedText(language, Res.string.pos_admin_exact_conversion_identity_revision_en, Res.string.pos_admin_exact_conversion_identity_revision_ar), "${conversion.id.value} / ${conversion.revision.value}")
            IdentifierText(posResolvedText(language, Res.string.pos_admin_source_base_unit_en, Res.string.pos_admin_source_base_unit_ar), "${conversion.sourceUnitId.value} → ${conversion.targetUnitId.value}")
            Text(posResolvedText(language, Res.string.pos_admin_exact_base_units_per_source_unit_en, Res.string.pos_admin_exact_base_units_per_source_unit_ar, conversion.rate.canonicalString()))
        }
        value.returnPromise?.let { promise ->
            IdentifierText(posResolvedText(language, Res.string.pos_admin_policy_revision_category_en, Res.string.pos_admin_policy_revision_category_ar),
                "${promise.policyId.value} / ${promise.policyRevision.value} / ${promise.categoryCode}")
        }
        value.containerDeposit?.let { deposit ->
            IdentifierText(posResolvedText(language, Res.string.pos_admin_deposit_liability_mapping_en, Res.string.pos_admin_deposit_liability_mapping_ar), deposit.liabilityMappingId.value)
            IdentifierText(posResolvedText(language, Res.string.pos_admin_deposit_tax_category_en, Res.string.pos_admin_deposit_tax_category_ar), deposit.taxCategoryId.value)
        }
        IdentifierText(posText(Res.string.pos_admin_publication_en, Res.string.pos_admin_publication_ar), value.publicationId.value)
        IdentifierText(posText(Res.string.pos_admin_sku_product_en, Res.string.pos_admin_sku_product_ar), "${value.skuId.value} / ${value.productId.value}")
        IdentifierText(posText(Res.string.pos_admin_base_unit_identity_en, Res.string.pos_admin_base_unit_identity_ar), value.baseUnitId.value)
        IdentifierText(posText(Res.string.pos_admin_price_rule_tax_policy_en, Res.string.pos_admin_price_rule_tax_policy_ar), "${value.priceRuleId.value} / ${value.taxPolicyId.value}")
    }
}

private fun unitDimensionText(value: UnitDimension, language: AppLanguage): String = language.text(when (value) {
    UnitDimension.COUNT -> posLocalText(Res.string.pos_admin_count_en, Res.string.pos_admin_count_ar)
    UnitDimension.MASS -> posLocalText(Res.string.pos_admin_mass_en, Res.string.pos_admin_mass_ar)
    UnitDimension.VOLUME -> posLocalText(Res.string.pos_admin_volume_en, Res.string.pos_admin_volume_ar)
    UnitDimension.LENGTH -> posLocalText(Res.string.pos_admin_length_en, Res.string.pos_admin_length_ar)
    UnitDimension.AREA -> posLocalText(Res.string.pos_admin_area_en, Res.string.pos_admin_area_ar)
    UnitDimension.DURATION -> posLocalText(Res.string.pos_admin_duration_en, Res.string.pos_admin_duration_ar)
})

@Composable
private fun CompanyField(title: String, content: String, bound: Int, enabled: Boolean,
    decimal: Boolean = false, number: Boolean = false, change: (String) -> Unit) {
    val keyboardType = when {
        number -> KeyboardType.Number
        decimal -> KeyboardType.Decimal
        else -> KeyboardType.Text
    }
    PosTextField(
        value = content,
        label = title,
        onChange = change,
        keyboard = keyboardType,
        enabled = enabled,
        maxLength = bound,
    )
}

@Composable
private fun CompanyOptionalDaysField(title: String, content: String, enabled: Boolean, invalid: Boolean,
    change: (String) -> Unit) {
    PosTextField(
        value = content,
        label = title,
        onChange = change,
        keyboard = KeyboardType.Number,
        enabled = enabled,
        maxLength = 64,
        isError = invalid,
    )
}

@Composable
private fun CompanyCheck(label: String, checked: Boolean, enabled: Boolean, changed: (Boolean) -> Unit) {
    PosCheckboxRow(label = label, checked = checked, onCheckedChange = changed, enabled = enabled)
}
