package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.UtcInstant
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.security.CompanyBusinessPublicationKind
import com.ukkera.pos.security.CompanyBusinessPublicationPhase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import com.ukkera.pos.app.resources.*

/** Entry-owned unsigned input and original coordinates; private native reviews never survive renewal. */
internal class LocalPricePolicyEntryDrafts {
    val lifetime = LocalConfigurationEntryLifetime()
    val editor = mutableStateOf<PricePolicyEditor?>(null)
    val retainedActionId = mutableStateOf<DomainId?>(null)
    val approvalHeld = mutableStateOf(false)
    val notice = mutableStateOf<LocalText?>(null)
    val uncertainOperationId = mutableStateOf<OperationId?>(null)
    val hasDraft: Boolean get() = editor.value != null
    fun retireAttachment() { lifetime.retire() }
    fun clear(denied: Boolean = false) {
        try { lifetime.retire(denied) }
        finally { editor.value = null; retainedActionId.value = null; approvalHeld.value = false; notice.value = null; uncertainOperationId.value = null }
    }
}

private val PRICE_POLICY_REVISION_REGEX = Regex("0|[1-9][0-9]*")
private val PRICE_POLICY_SCALE_REGEX = Regex("[0-6]")

/** Literal unsigned choices. Publication and default entry IDs are generated once per new draft. */
internal data class PricePolicyEditor(
    val publicationId: DomainId = DomainId.random(),
    val entryId: String = DomainId.random().value,
    val revision: String = "",
    val skuId: String = "",
    val ruleId: String = "",
    val branchOverridesEnabled: Boolean = false,
    val referenceUnitId: String = "",
    val referenceScale: String = "",
    val referenceQuantity: String = "",
    val effectiveFrom: String = "",
    val effectiveUntil: String = "",
    val frozen: Boolean = false,
) {
    fun toDraft(): LocalPricePolicyPublicationDraft {
        val normalizedRevision = normalizeAsciiDigits(revision.trim())
        val normalizedScale = normalizeAsciiDigits(referenceScale.trim())
        val normalizedQuantity = normalizeNumericInput(referenceQuantity)
        require(normalizedRevision.matches(PRICE_POLICY_REVISION_REGEX))
        require(normalizedScale.matches(PRICE_POLICY_SCALE_REGEX))
        return LocalPricePolicyPublicationDraft(publicationId, DomainId(entryId), Revision(normalizedRevision.toLong()),
            DomainId(skuId), DomainId(ruleId), branchOverridesEnabled,
            Quantity.parse(DomainId(referenceUnitId), normalizedQuantity, normalizedScale.toInt()),
            UtcInstant.parseCanonical(effectiveFrom), effectiveUntil.takeIf { it.isNotEmpty() }?.let(UtcInstant::parseCanonical))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PricePolicyEditorFields(
    input: PricePolicyEditor,
    enabled: Boolean,
    skuOptions: List<PosPickerOption<LocalRecord>>,
    selectedSkuOption: PosPickerOption<LocalRecord>?,
    skuSearchQuery: String,
    onSkuSearchQueryChange: (String) -> Unit,
    skuLoading: Boolean,
    skuHasMore: Boolean,
    skuLoadingMore: Boolean,
    onSkuLoadMore: () -> Unit,
    onSelectSku: (PosPickerOption<LocalRecord>?) -> Unit,
    change: (PricePolicyEditor) -> Unit,
) {
    val language = LocalAppLanguage.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            posText(Res.string.pos_w18_cp_policy_draft_header_en, Res.string.pos_w18_cp_policy_draft_header_ar),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f),
        )
        Wave18InfoDetailsButton(
            title = posText(Res.string.pos_w18_cp_manual_ids_btn_en, Res.string.pos_w18_cp_manual_ids_btn_ar),
            subtitle = posText(Res.string.pos_w18_cp_manual_ids_sub_en, Res.string.pos_w18_cp_manual_ids_sub_ar),
            entries = listOf(
                PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_admin_original_publication_id_en, Res.string.pos_admin_original_publication_id_ar, ""), input.publicationId.value),
                PosTechnicalDetailEntry(posText(Res.string.pos_admin_price_policy_entry_id_explicit_exist_en, Res.string.pos_admin_price_policy_entry_id_explicit_exist_ar), input.entryId),
            ),
            extraContent = {
                Wave17ResponsivePair(
                    first = {
                        PricePolicyField(input.skuId, posText(Res.string.pos_admin_exact_existing_sku_id_en, Res.string.pos_admin_exact_existing_sku_id_ar), enabled) { change(input.copy(skuId = it)) }
                    },
                    second = {
                        PricePolicyField(input.ruleId, posText(Res.string.pos_admin_exact_existing_company_price_rule_id_en, Res.string.pos_admin_exact_existing_company_price_rule_id_ar), enabled) { change(input.copy(ruleId = it)) }
                    },
                )
                Wave17ResponsivePair(
                    first = {
                        PricePolicyField(input.referenceUnitId, posText(Res.string.pos_admin_authorization_reference_base_unit_id_en, Res.string.pos_admin_authorization_reference_base_unit_id_ar), enabled) { change(input.copy(referenceUnitId = it)) }
                    },
                    second = {
                        PricePolicyField(input.entryId, posText(Res.string.pos_admin_price_policy_entry_id_explicit_exist_en, Res.string.pos_admin_price_policy_entry_id_explicit_exist_ar), enabled) { change(input.copy(entryId = it)) }
                    },
                )
                PosSecondaryButton(
                    text = posText(Res.string.pos_w12_b3_regenerate_id_en, Res.string.pos_w12_b3_regenerate_id_ar),
                    glyph = Glyph.REFRESH,
                    onClick = { if (enabled) change(input.copy(entryId = DomainId.random().value)) },
                    enabled = enabled,
                )
            },
        )
    }
    Wave17ResponsivePair(
        first = {
            PosSearchablePickerField(
                selected = selectedSkuOption,
                options = skuOptions,
                onSelect = onSelectSku,
                label = posText(Res.string.pos_w17_cp_price_policy_pick_sku_en, Res.string.pos_w17_cp_price_policy_pick_sku_ar),
                placeholder = posText(Res.string.pos_w17_cp_price_policy_pick_sku_placeholder_en, Res.string.pos_w17_cp_price_policy_pick_sku_placeholder_ar),
                enabled = enabled,
                clearable = true,
                query = skuSearchQuery,
                onQueryChange = onSkuSearchQueryChange,
                loading = skuLoading,
                hasMore = skuHasMore,
                loadingMore = skuLoadingMore,
                onLoadMore = onSkuLoadMore,
            )
        },
        second = {
            PricePolicyField(input.revision, posText(Res.string.pos_admin_policy_entry_revision_exact_decimal_en, Res.string.pos_admin_policy_entry_revision_exact_decimal_ar), enabled, KeyboardType.Number) { change(input.copy(revision = it)) }
        },
    )
    ConfirmRow(posText(Res.string.pos_admin_policy_permits_branch_overrides_en, Res.string.pos_admin_policy_permits_branch_overrides_ar), input.branchOverridesEnabled, enabled) {
        change(input.copy(branchOverridesEnabled = it))
    }
    Wave17ResponsivePair(
        first = {
            PricePolicyField(input.referenceQuantity, posText(Res.string.pos_admin_positive_authorization_reference_qua_en, Res.string.pos_admin_positive_authorization_reference_qua_ar), enabled, KeyboardType.Decimal) { change(input.copy(referenceQuantity = it)) }
        },
        second = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    posText(Res.string.pos_admin_exact_sku_quantity_precision_0_6_en, Res.string.pos_admin_exact_sku_quantity_precision_0_6_ar),
                    style = MaterialTheme.typography.labelMedium,
                    color = Muted,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    (0..6).forEach { scale ->
                        val scaleStr = scale.toString()
                        PosChip(
                            selected = normalizeAsciiDigits(input.referenceScale.trim()) == scaleStr,
                            onClick = { if (enabled) change(input.copy(referenceScale = scaleStr)) },
                            enabled = enabled,
                            label = language.digits(scaleStr),
                        )
                    }
                }
            }
        },
    )
    Wave17ResponsivePair(
        first = {
            PosDateTimePickerField(
                valueIso = input.effectiveFrom.takeIf { it.isNotBlank() },
                onValueChange = { change(input.copy(effectiveFrom = it.orEmpty())) },
                label = posText(Res.string.pos_w12_b3_effective_from_label_en, Res.string.pos_w12_b3_effective_from_label_ar),
                enabled = enabled,
                allowNoExpiry = false,
                showNowChip = true,
            )
        },
        second = {
            PosDateTimePickerField(
                valueIso = input.effectiveUntil.takeIf { it.isNotBlank() },
                onValueChange = { change(input.copy(effectiveUntil = it.orEmpty())) },
                label = posText(Res.string.pos_w12_b3_effective_until_label_en, Res.string.pos_w12_b3_effective_until_label_ar),
                enabled = enabled,
                allowNoExpiry = true,
                showNowChip = true,
            )
        },
    )
}

@Composable
private fun PricePolicyField(
    value: String,
    title: String,
    enabled: Boolean,
    keyboardType: KeyboardType = KeyboardType.Text,
    change: (String) -> Unit,
) {
    PosTextField(
        value = value,
        label = title,
        onChange = { if (enabled) change(it) },
        keyboard = keyboardType,
        enabled = enabled,
        maxLength = 96,
    )
}

@Composable
private fun PricePolicyPreview(
    preview: LocalPricePolicyPublicationPreview,
    extraEntries: List<PosTechnicalDetailEntry> = emptyList(),
) {
    val language = LocalAppLanguage.current
    val definition = preview.definition
    val quantity = definition.authorizationReferenceQuantity
    HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                posText(Res.string.pos_admin_exact_retained_price_policy_review_en, Res.string.pos_admin_exact_retained_price_policy_review_ar),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            Wave18InfoDetailsButton(
                title = posText(Res.string.pos_w17_cp_tech_signing_title_en, Res.string.pos_w17_cp_tech_signing_title_ar),
                subtitle = posText(Res.string.pos_w17_cp_tech_signing_sub_en, Res.string.pos_w17_cp_tech_signing_sub_ar),
                entries = listOf(
                    PosTechnicalDetailEntry(posText(Res.string.pos_admin_company_en, Res.string.pos_admin_company_ar, ""), preview.companyId.value),
                    PosTechnicalDetailEntry(posText(Res.string.pos_admin_publication_277755_en, Res.string.pos_admin_publication_277755_ar, ""), definition.publicationId.value),
                    PosTechnicalDetailEntry(posText(Res.string.pos_admin_policy_entry_revision_en, Res.string.pos_admin_policy_entry_revision_ar, definition.entryId.value, definition.revision.value), "${definition.entryId.value} / ${definition.revision.value}"),
                    PosTechnicalDetailEntry(posText(Res.string.pos_admin_sku_en, Res.string.pos_admin_sku_ar, ""), definition.skuId.value),
                    PosTechnicalDetailEntry(posText(Res.string.pos_admin_company_price_rule_en, Res.string.pos_admin_company_price_rule_ar, ""), definition.ruleId.value),
                    PosTechnicalDetailEntry(
                        posText(Res.string.pos_admin_reference_base_unit_en, Res.string.pos_admin_reference_base_unit_ar, ""),
                        posResolvedText(language, Res.string.pos_w18_cp_unit_scale_en, Res.string.pos_w18_cp_unit_scale_ar, quantity.unitId.value, language.digits(quantity.scale.toString())),
                    ),
                ) + extraEntries,
            )
        }
        Wave17SummaryRow(
            label = posText(Res.string.pos_w17_cp_price_policy_overrides_label_en, Res.string.pos_w17_cp_price_policy_overrides_label_ar),
            value = if (definition.branchOverridesEnabled) {
                posText(Res.string.pos_w17_cp_price_policy_allowed_en, Res.string.pos_w17_cp_price_policy_allowed_ar)
            } else {
                posText(Res.string.pos_w17_cp_price_policy_locked_en, Res.string.pos_w17_cp_price_policy_locked_ar)
            },
        )
        Wave17SummaryRow(
            label = posText(Res.string.pos_w17_cp_price_policy_ref_qty_en, Res.string.pos_w17_cp_price_policy_ref_qty_ar),
            value = language.digits(pricePolicyQuantityText(quantity)),
        )
        Wave17SummaryRow(
            label = posText(Res.string.pos_w17_cp_price_policy_effective_from_en, Res.string.pos_w17_cp_price_policy_effective_from_ar),
            value = formatDisplayDateTime(definition.effectiveFrom.canonicalString(), language),
        )
        Wave17SummaryRow(
            label = posText(Res.string.pos_w17_cp_price_policy_effective_until_en, Res.string.pos_w17_cp_price_policy_effective_until_ar),
            value = definition.effectiveUntil?.let { formatDisplayDateTime(it.canonicalString(), language) }
                ?: posText(Res.string.pos_admin_no_expiry_specified_en, Res.string.pos_admin_no_expiry_specified_ar),
        )
    }
}

private fun pricePolicyQuantityText(quantity: Quantity): String =
    formatFixedDecimal(quantity.scaled, quantity.scale)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalPricePolicyPublicationCard(runtime: UkkeraRuntime, token: NavigationToken,
    drafts: LocalPricePolicyEntryDrafts, parentReady: Boolean, mayStartNew: Boolean,
    guardChanged: (draft: Boolean, working: Boolean) -> Unit, employeeAccessDenied: () -> Unit,
    receiptStaged: (NavigationToken) -> Unit,
    workHost: PublicationCardWorkHost? = null) {
    val session = runtime.localSessionFor(token) ?: return
    val presentation by runtime.presentation.collectAsState()
    val attachment = presentation.localAttachment
    val identity = drafts.lifetime.identity
    val gateway = remember(session, attachment) { session.companyCatalog.pricePolicies }
    val language = LocalAppLanguage.current
    if (!gateway.configured) {
        Notice(posResolvedText(language, Res.string.pos_admin_native_company_price_policy_authorin_en, Res.string.pos_admin_native_company_price_policy_authorin_ar), info = true)
        return
    }
    val fallbackScope = rememberCoroutineScope()
    val effectiveWorkHost = workHost ?: remember(fallbackScope) { PublicationCardWorkHost(fallbackScope) }
    val cardWorkKey = "price-policy"
    val skuMoreWorkKey = "price-policy-sku-more"
    val skuDetailWorkKey = "price-policy-sku-detail"
    val hostWorking by effectiveWorkHost.isWorking(cardWorkKey).collectAsState()
    val latestToken by rememberUpdatedState(token)
    val latestParent by rememberUpdatedState(parentReady)
    val latestMayStart by rememberUpdatedState(mayStartNew)
    val latestGuard by rememberUpdatedState(guardChanged)
    val latestDenied by rememberUpdatedState(employeeAccessDenied)
    val latestStaged by rememberUpdatedState(receiptStaged)
    var alive by remember(session, token.entryId, attachment, identity) { mutableStateOf(true) }
    var generation by remember(session, token.entryId, attachment, identity) { mutableLongStateOf(0L) }
    var localWorking by remember(session, token.entryId, attachment, identity) { mutableStateOf(false) }
    var criticalWorking by remember(session, token.entryId, attachment, identity) { mutableStateOf(false) }
    val working = localWorking || hostWorking
    var work by remember(session, token.entryId, attachment, identity) { mutableStateOf<Job?>(null) }
    var status by remember(session, token.entryId, attachment, identity) { mutableStateOf<LocalPricePolicyPublicationStatus?>(null) }
    var statusRequested by remember(session, token.entryId, attachment, identity) { mutableStateOf(drafts.lifetime.accessDenied) }
    var review by remember(session, token.entryId, attachment, identity) { mutableStateOf<LocalPricePolicyPublicationReview?>(null) }
    var completed by remember(session, token.entryId, attachment, identity) { mutableStateOf<LocalPricePolicyPublicationCompleted?>(null) }
    var problem by remember(session, token.entryId, attachment, identity) {
        mutableStateOf<LocalServiceProblem?>(LocalServiceProblem.DENIED.takeIf { drafts.lifetime.accessDenied })
    }
    var rejectionNotice by remember(session, token.entryId, attachment, identity) { mutableStateOf<LocalText?>(null) }
    var headLogin by remember(session, token.entryId, attachment, identity) { mutableStateOf("") }
    var headSecret by remember(session, token.entryId, attachment, identity) { mutableStateOf("") }
    var exactApproved by remember(session, token.entryId, attachment, identity) { mutableStateOf(false) }
    var page by remember(session, token.entryId, attachment, identity) { mutableIntStateOf(0) }
    var refreshPending by remember(session, token.entryId, attachment, identity) { mutableStateOf(false) }
    var stagedNeedsPending by remember(session, token.entryId, attachment, identity) { mutableStateOf(false) }
    var editor by drafts.editor
    var original by drafts.retainedActionId
    var approvalHeld by drafts.approvalHeld
    var notice by drafts.notice
    var uncertainOperationId by drafts.uncertainOperationId
    var skuOptions by remember(session, attachment, identity) { mutableStateOf<List<PosPickerOption<LocalRecord>>>(emptyList()) }
    var selectedSkuOption by remember(session, attachment, identity) { mutableStateOf<PosPickerOption<LocalRecord>?>(null) }
    var skuSearchQuery by remember(session, attachment, identity) { mutableStateOf("") }
    var skuLoading by remember(session, attachment, identity) { mutableStateOf(false) }
    var skuLoadingMore by remember(session, attachment, identity) { mutableStateOf(false) }
    var skuNextCursor by remember(session, attachment, identity) { mutableStateOf<String?>(null) }

    LaunchedEffect(editor != null, skuSearchQuery, session, attachment) {
        if (editor == null) return@LaunchedEffect
        if (skuSearchQuery.isNotBlank()) delay(250)
        skuLoading = true
        val loaded = runCatching {
            session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CATALOG, search = skuSearchQuery.trim()))
        }.onFailure { if (it is CancellationException) throw it }.getOrNull()
        val available = (loaded as? LocalReadResult.Available)?.page
        val skus = available?.records.orEmpty().filter { it.reference.kind == LocalRecordKind.SKU }
        skuOptions = skus.map { rec ->
            val code = extractSkuCodeFromRecord(rec)
            PosPickerOption(
                id = rec.reference.id.value,
                value = rec,
                title = language.text(rec.title),
                subtitle = code?.let { isolateIdentifiersInRtl(it, language) },
                badge = rec.status?.let { language.text(it) },
            )
        }
        skuNextCursor = available?.nextCursor
        skuLoading = false
    }

    fun entryOwns(): Boolean = drafts.lifetime.isCurrent(identity) &&
        runtime.ownsLocalAttachment(session, latestToken, attachment)
    fun owns(): Boolean = alive && entryOwns()
    fun callbackCurrent(): Boolean = owns() && runtime.navigator.isCurrent(latestToken)
    fun ready(): Boolean = callbackCurrent() && !working && latestParent
    fun syncGuard() { if (owns()) latestGuard(drafts.hasDraft || review != null, criticalWorking) }
    fun unavailable(value: LocalServiceProblem, native: SelfOwnedInstallationFailureV1? = null) {
        headSecret = ""; exactApproved = false
        if (value == LocalServiceProblem.DENIED && native != SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED) {
            latestDenied(); return
        }
        problem = value
        if (value == LocalServiceProblem.SESSION_ENDED) runtime.localSessionEnded(session)
    }
    fun adopt(result: LocalPricePolicyPublicationResult, expectedOriginal: DomainId? = null,
        expectedDraft: LocalPricePolicyPublicationDraft? = null) {
        val preview = when (result) {
            is LocalPricePolicyPublicationResult.Review -> result.review.preview
            is LocalPricePolicyPublicationResult.Completed -> result.publication.preview
            is LocalPricePolicyPublicationResult.Unavailable -> null
        }
        val actionId = when (result) {
            is LocalPricePolicyPublicationResult.Review -> result.review.displayAction.originalActionId
            is LocalPricePolicyPublicationResult.Completed -> result.publication.originalActionId
            is LocalPricePolicyPublicationResult.Unavailable -> null
        }
        if (preview != null && (preview.companyId != session.display.companyId ||
                expectedDraft != null && preview.definition != expectedDraft ||
                expectedOriginal != null && actionId != expectedOriginal)) {
            unavailable(LocalServiceProblem.UNAVAILABLE); return
        }
        if (result is LocalPricePolicyPublicationResult.Review) {
            val proposal = result.review.displayAction.proposal
            val definition = result.review.preview.definition
            if (proposal.kind != CompanyBusinessPublicationKind.PRICE_POLICY_V1 ||
                proposal.company.companyId != result.review.preview.companyId ||
                proposal.publicationId != definition.publicationId || proposal.entityId != definition.entryId) {
                unavailable(LocalServiceProblem.UNAVAILABLE); return
            }
        }
        when (result) {
            is LocalPricePolicyPublicationResult.Review -> {
                original = result.review.displayAction.originalActionId
                review = result.review; completed = null; editor = null
                headLogin = result.review.displayAction.headLogin; headSecret = ""; exactApproved = false
                rejectionNotice = null
                // A successful native PREPARED review, not a failure hint, permits a new explicit approval.
                approvalHeld = false
            }
            is LocalPricePolicyPublicationResult.Completed -> {
                original = result.publication.originalActionId
                completed = result.publication; review = null; editor = null
                headLogin = ""; headSecret = ""; exactApproved = false; approvalHeld = true
                uncertainOperationId = null; rejectionNotice = null
                notice = posLocalText(Res.string.pos_admin_company_signing_completed_receiving_en, Res.string.pos_admin_company_signing_completed_receiving_ar)
            }
            is LocalPricePolicyPublicationResult.Unavailable -> unavailable(result.problem, result.nativeReason)
        }
    }
    fun runAction(secret: CharArray? = null, statusRead: Boolean = false, critical: Boolean = true, body: suspend (markStaged: () -> Unit) -> Unit): Boolean {
        if (!(if (statusRead) owns() && runtime.navigator.isStructurallyCurrent(latestToken) && !working && latestParent else ready())) { secret?.fill('\u0000'); return false }
        val ticket = ++generation
        var stagedCompleted = false
        problem = null; rejectionNotice = null; localWorking = true; criticalWorking = critical; syncGuard()
        val launched = effectiveWorkHost.launch(
            cardKey = cardWorkKey,
            secret = secret,
            onFinally = {
                if (owns() && ticket == generation) {
                    headSecret = ""
                    if (secret != null) headLogin = ""
                    localWorking = false; criticalWorking = false; work = null; syncGuard()
                    if (stagedCompleted || refreshPending) { refreshPending = false; latestStaged(runtime.navigator.token()) }
                } else if (!alive && entryOwns()) {
                    localWorking = false; criticalWorking = false; work = null
                    latestGuard(drafts.hasDraft, false)
                    if (stagedCompleted) latestStaged(runtime.navigator.token())
                }
            },
        ) {
            try { body { stagedCompleted = true } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { if (owns() && ticket == generation) unavailable(LocalServiceProblem.UNAVAILABLE) }
        }
        if (launched == null) {
            localWorking = false; criticalWorking = false; syncGuard()
            return false
        }
        work = launched
        return true
    }
    fun readStatus() {
        if (runAction(critical = false, statusRead = true) {
            val result = gateway.status()
            currentCoroutineContext().ensureActive()
            if (owns()) when (result) {
                is LocalPricePolicyPublicationStatusResult.Available -> {
                    val references = result.status.references
                    if (references.size > 256 || references.any { it.kind != CompanyBusinessPublicationKind.PRICE_POLICY_V1 } ||
                        references.map { it.originalActionId }.distinct().size != references.size ||
                        references.map { it.publicationId }.distinct().size != references.size) {
                        status = null; unavailable(LocalServiceProblem.UNAVAILABLE)
                    } else { status = result.status; page = 0; drafts.lifetime.accessObserved() }
                }
                is LocalPricePolicyPublicationStatusResult.Unavailable -> {
                    status = null; unavailable(result.problem, result.nativeReason)
                }
            }
        }) statusRequested = true
    }
    fun retire() {
        alive = false; generation++
        val job = work; work = null
        headSecret = ""; headLogin = ""; exactApproved = false
        review = null; completed = null; status = null; rejectionNotice = null; refreshPending = false; localWorking = false; criticalWorking = false
        effectiveWorkHost.cancel(cardWorkKey)
        effectiveWorkHost.cancel(skuMoreWorkKey)
        effectiveWorkHost.cancel(skuDetailWorkKey)
        job?.cancel()
    }
    fun detachOnScroll() {
        alive = false; generation++
        headSecret = ""; headLogin = ""; exactApproved = false
        review = null; completed = null; status = null; rejectionNotice = null; refreshPending = false; localWorking = false; criticalWorking = false
    }
    DisposableEffect(session, token.entryId, attachment, identity) {
        alive = true
        val release = drafts.lifetime.attach(identity, ::retire)
        syncGuard()
        onDispose {
            val wasCurrent = owns()
            release()
            if (workHost != null) {
                detachOnScroll()
                if (wasCurrent) latestGuard(drafts.hasDraft, criticalWorking && effectiveWorkHost.isWorkingNow(cardWorkKey))
            } else {
                retire()
                if (wasCurrent) latestGuard(drafts.hasDraft, false)
            }
        }
    }
    val statusPhase = effectiveWorkHost.LoadPublicationStatus(
        runtime, token, identity, cardWorkKey, parentReady, drafts.lifetime.accessDenied,
        statusRequested, status != null, working,
    ) { readStatus() }
    val loadingStatus = statusPhase == PublicationStatusState.Idle || statusPhase == PublicationStatusState.Loading


    PosCard {
        Wave17IconHeader(
            glyph = Glyph.WALLET,
            title = posText(Res.string.pos_w17_cp_price_policy_title_en, Res.string.pos_w17_cp_price_policy_title_ar),
            subtitle = posText(Res.string.pos_w17_cp_price_policy_sub_en, Res.string.pos_w17_cp_price_policy_sub_ar),
        )
        PosFixedProgressSlot(visible = working || loadingStatus)
        problem?.let { Notice(localProblem(it), caution = true, screen = "catalog.price_policy", code = "POS-CAT-013") }
        rejectionNotice?.let {
            Notice(
                language.text(it),
                caution = true,
                code = "POS-CAT-032",
                screen = "catalog.price_policy",
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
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
                    Notice(language.text(noticeText), info = true, screen = "catalog.price_policy", modifier = Modifier.weight(1f))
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
                Notice(language.text(noticeText), info = true, screen = "catalog.price_policy")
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
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (editor == null && review == null && completed == null) {
                PosPrimaryButton(
                    text = posText(Res.string.pos_admin_propose_company_price_policy_en, Res.string.pos_admin_propose_company_price_policy_ar),
                    glyph = Glyph.PLUS,
                    onClick = {
                        if (ready() && latestMayStart && status?.mayPrepare == true) {
                            editor = PricePolicyEditor(); selectedSkuOption = null; original = null; approvalHeld = false; notice = null; uncertainOperationId = null; stagedNeedsPending = false; syncGuard()
                        }
                    },
                    enabled = ready() && mayStartNew && status?.mayPrepare == true,
                )
            }
            PosSecondaryButton(
                text = posText(Res.string.pos_admin_refresh_current_access_retained_publ_en, Res.string.pos_admin_refresh_current_access_retained_publ_ar),
                glyph = Glyph.REFRESH,
                onClick = ::readStatus,
                enabled = ready(),
            )
        }
        editor?.let { input ->
            PricePolicyEditorFields(
                input = input,
                enabled = ready() && !input.frozen,
                skuOptions = skuOptions,
                selectedSkuOption = selectedSkuOption?.takeIf { it.id == input.skuId }
                    ?: skuOptions.firstOrNull { it.id == input.skuId },
                skuSearchQuery = skuSearchQuery,
                onSkuSearchQueryChange = { skuSearchQuery = it },
                skuLoading = skuLoading,
                skuHasMore = skuNextCursor != null,
                skuLoadingMore = skuLoadingMore,
                onSkuLoadMore = {
                    val cursor = skuNextCursor ?: return@PricePolicyEditorFields
                    if (skuLoadingMore || skuLoading) return@PricePolicyEditorFields
                    val querySnapshot = skuSearchQuery.trim()
                    skuLoadingMore = true
                    val launched = effectiveWorkHost.launch(
                        cardKey = skuMoreWorkKey,
                        onFinally = { if (owns()) skuLoadingMore = false },
                    ) {
                        val loaded = runCatching {
                            session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CATALOG, search = querySnapshot, cursor = cursor))
                        }.onFailure { if (it is CancellationException) throw it }.getOrNull()
                        currentCoroutineContext().ensureActive()
                        if (!owns()) return@launch
                        val available = (loaded as? LocalReadResult.Available)?.page
                        if (available != null) {
                            val next = available.records.filter { it.reference.kind == LocalRecordKind.SKU }.map { rec ->
                                val code = extractSkuCodeFromRecord(rec)
                                PosPickerOption(
                                    id = rec.reference.id.value,
                                    value = rec,
                                    title = language.text(rec.title),
                                    subtitle = code?.let { isolateIdentifiersInRtl(it, language) },
                                    badge = rec.status?.let { language.text(it) },
                                )
                            }
                            skuOptions = (skuOptions + next).distinctBy { it.id }
                            skuNextCursor = available.nextCursor
                        }
                    }
                    if (launched == null) skuLoadingMore = false
                },
                onSelectSku = { opt ->
                    if (ready() && editor?.frozen == false) {
                        selectedSkuOption = opt
                        val nextId = opt?.value?.reference?.id?.value.orEmpty()
                        editor = if (opt == null) {
                            input.copy(skuId = "", referenceScale = "", referenceUnitId = "", ruleId = "")
                        } else {
                            input.copy(skuId = nextId)
                        }
                        syncGuard()
                        effectiveWorkHost.cancel(skuDetailWorkKey)
                        if (opt != null) {
                            val ref = opt.value.reference
                            effectiveWorkHost.launch(cardKey = skuDetailWorkKey) {
                                val detail = runCatching {
                                    session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CATALOG, reference = ref))
                                }.onFailure { if (it is CancellationException) throw it }.getOrNull()
                                currentCoroutineContext().ensureActive()
                                if (!owns()) return@launch
                                val detailPage = (detail as? LocalReadResult.Available)?.page ?: return@launch
                                val controls = detailPage.priceControls
                                val detectedScale = extractSkuQuantityScale(detailPage)
                                val current = editor
                                if (current != null && !current.frozen && current.skuId == nextId) {
                                    editor = current.copy(
                                        referenceScale = detectedScale.toString(),
                                        referenceUnitId = controls?.unitId?.value ?: current.referenceUnitId,
                                        ruleId = controls?.activePriceRuleId?.value ?: current.ruleId,
                                    )
                                    syncGuard()
                                }
                            }
                        }
                    }
                },
                change = { changed ->
                    if (ready() && editor?.frozen == false) { editor = changed; syncGuard() }
                },
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PosPrimaryButton(
                    text = if (input.frozen) posResolvedText(language, Res.string.pos_admin_retry_the_same_exact_proposal_recove_7413e2_en, Res.string.pos_admin_retry_the_same_exact_proposal_recove_7413e2_ar) else posResolvedText(language, Res.string.pos_admin_retain_exact_proposal_and_review_en, Res.string.pos_admin_retain_exact_proposal_and_review_ar),
                    glyph = Glyph.CHECK,
                    onClick = {
                        val draft = try { editor?.toDraft() } catch (_: IllegalArgumentException) { unavailable(LocalServiceProblem.INVALID_INPUT); null }
                            catch (_: ArithmeticException) { unavailable(LocalServiceProblem.INVALID_INPUT); null }
                        if (draft != null && ready() && (input.frozen || (latestMayStart && status?.mayPrepare == true))) {
                            // Preserve the exact proposal whenever retention may have started, including cancellation.
                            editor = input.copy(frozen = true)
                            runAction {
                                val result = gateway.prepare(draft)
                                currentCoroutineContext().ensureActive()
                                if (owns()) adopt(result, expectedDraft = draft)
                            }
                        }
                    },
                    enabled = ready() && (input.frozen || (mayStartNew && status?.mayPrepare == true)),
                )
                PosSecondaryButton(
                    text = posResolvedText(language, Res.string.pos_admin_dismiss_input_preserve_any_native_re_en, Res.string.pos_admin_dismiss_input_preserve_any_native_re_ar),
                    onClick = { if (ready()) { editor = null; selectedSkuOption = null; syncGuard() } },
                    enabled = ready(),
                )
            }
            if (input.frozen) Notice(posResolvedText(language, Res.string.pos_admin_input_is_frozen_after_retention_was_en, Res.string.pos_admin_input_is_frozen_after_retention_was_ar), info = true, screen = "catalog.price_policy")
        }
        original?.let { id ->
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
                        PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_admin_original_native_action_en, Res.string.pos_admin_original_native_action_ar, ""), id.value),
                    ),
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PosSecondaryButton(text = posResolvedText(language, Res.string.pos_admin_re_read_original_review_en, Res.string.pos_admin_re_read_original_review_ar), onClick = { runAction {
                    val result = gateway.review(id); currentCoroutineContext().ensureActive(); if (owns()) adopt(result, expectedOriginal = id)
                } }, enabled = ready())
                PosSecondaryButton(text = posResolvedText(language, Res.string.pos_admin_recover_original_signing_output_en, Res.string.pos_admin_recover_original_signing_output_ar), onClick = { runAction {
                    val result = gateway.completed(id); currentCoroutineContext().ensureActive(); if (owns()) adopt(result, expectedOriginal = id)
                } }, enabled = ready())
            }
        }
        review?.let { exact ->
            PricePolicyPreview(exact.preview)
            HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Wave17IconHeader(
                    glyph = Glyph.SHIELD,
                    title = posText(Res.string.pos_w17_cp_owner_confirm_title_en, Res.string.pos_w17_cp_owner_confirm_title_ar),
                    subtitle = posResolvedText(language, Res.string.pos_admin_company_head_en, Res.string.pos_admin_company_head_ar, exact.displayAction.companyName, exact.displayAction.headName),
                    trailing = {
                        Wave18InfoDetailsButton(
                            title = posText(Res.string.pos_w17_cp_tech_signing_title_en, Res.string.pos_w17_cp_tech_signing_title_ar),
                            subtitle = posText(Res.string.pos_w17_cp_tech_signing_sub_en, Res.string.pos_w17_cp_tech_signing_sub_ar),
                            entries = listOf(
                                PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_admin_original_root_fingerprint_en, Res.string.pos_admin_original_root_fingerprint_ar, ""), exact.displayAction.rootFingerprint),
                                PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_admin_exact_content_digest_en, Res.string.pos_admin_exact_content_digest_ar, ""), exact.displayAction.proposal.contentDigest.value),
                            ),
                        )
                    },
                )
                if (approvalHeld) Notice(posResolvedText(language, Res.string.pos_admin_an_approval_was_attempted_recover_or_en, Res.string.pos_admin_an_approval_was_attempted_recover_or_ar), caution = true, code = "POS-CAT-012", screen = "price.policy.publication.card")
                Wave17ResponsivePair(
                    first = {
                        OutlinedTextField(
                            headLogin,
                            { if (ready() && !approvalHeld) headLogin = it },
                            enabled = ready() && !approvalHeld,
                            singleLine = true,
                            label = { Text(posText(Res.string.pos_admin_original_company_head_login_en, Res.string.pos_admin_original_company_head_login_ar)) },
                            shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    },
                    second = {
                        PosPasswordField(
                            value = headSecret,
                            onValueChange = { if (ready() && !approvalHeld) headSecret = it },
                            label = posText(Res.string.pos_admin_head_password_transient_en, Res.string.pos_admin_head_password_transient_ar),
                            enabled = ready() && !approvalHeld,
                        )
                    },
                )
                ConfirmRow(posResolvedText(language, Res.string.pos_admin_i_reviewed_these_exact_policy_values_en, Res.string.pos_admin_i_reviewed_these_exact_policy_values_ar), exactApproved, ready() && !approvalHeld) { exactApproved = it }
                PosPrimaryButton(
                    text = posResolvedText(language, Res.string.pos_admin_authenticate_head_and_sign_exact_rev_en, Res.string.pos_admin_authenticate_head_and_sign_exact_rev_ar),
                    glyph = Glyph.SHIELD,
                    onClick = {
                        if (ready() && !approvalHeld && exactApproved && headLogin.isNotBlank() && headSecret.isNotEmpty()) {
                            val login = headLogin; val secret = headSecret.toCharArray(); headSecret = ""; exactApproved = false; approvalHeld = true
                            runAction(secret) {
                                val result = gateway.approve(exact, login, secret)
                                currentCoroutineContext().ensureActive()
                                if (owns()) adopt(result, expectedOriginal = exact.displayAction.originalActionId, expectedDraft = exact.preview.definition)
                            }
                        }
                    },
                    enabled = ready() && !approvalHeld && exactApproved && headLogin.isNotBlank() && headSecret.isNotEmpty(),
                )
            }
        }
        completed?.let { output ->
            PricePolicyPreview(
                preview = output.preview,
                extraEntries = listOf(
                    PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_admin_original_root_fingerprint_en, Res.string.pos_admin_original_root_fingerprint_ar, ""), output.rootFingerprint),
                ),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PosPrimaryButton(
                    text = posText(Res.string.pos_w12_b3_receive_now_en, Res.string.pos_w12_b3_receive_now_ar),
                    glyph = Glyph.CHECK,
                    onClick = { runAction { markStaged ->
                        val result = gateway.stageReceipt(output.originalActionId)
                        currentCoroutineContext().ensureActive()
                        val entryOwned = entryOwns()
                        when (result) {
                            is LocalStageResult.Staged -> {
                                if (result.operation.action != LocalAction.PRICE_POLICY_RECEIVE ||
                                    result.operation.operationId != OperationId(output.originalActionId.value)) {
                                    if (owns()) unavailable(LocalServiceProblem.UNAVAILABLE)
                                    return@runAction
                                }
                                val submitted = session.workflows.submit(result.operation.operationId)
                                currentCoroutineContext().ensureActive()
                                when (submitted) {
                                    is LocalOperationResult.Recorded -> {
                                        val acked = session.workflows.acknowledgeRecorded(submitted.operationId) is LocalAcknowledgementResult.Acknowledged
                                        runtime.notifyPendingChanged()
                                        if (submitted.decision == LocalRecordedDecision.APPLIED) {
                                            if (entryOwned) {
                                                uncertainOperationId = null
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
                                                refreshPending = true
                                            }
                                        } else {
                                            if (entryOwned) {
                                                uncertainOperationId = null
                                                notice = null
                                                markStaged()
                                            }
                                            if (owns()) {
                                                rejectionNotice = submitted.message
                                                review = null; completed = null
                                                stagedNeedsPending = !acked
                                                refreshPending = true
                                            }
                                        }
                                    }
                                    is LocalOperationResult.Pending,
                                    is LocalOperationResult.Unresolved,
                                    -> {
                                        runtime.notifyPendingChanged()
                                        if (entryOwned) {
                                            uncertainOperationId = null
                                            notice = posLocalText(Res.string.pos_w12_b3_activation_pending_notice_en, Res.string.pos_w12_b3_activation_pending_notice_ar)
                                            markStaged()
                                        }
                                        if (owns()) {
                                            rejectionNotice = null
                                            review = null; completed = null
                                            stagedNeedsPending = true
                                            refreshPending = true
                                        }
                                    }
                                }
                            }
                            is LocalStageResult.Uncertain -> {
                                if (result.operationId != OperationId(output.originalActionId.value)) {
                                    if (owns()) unavailable(LocalServiceProblem.UNAVAILABLE)
                                    return@runAction
                                }
                                runtime.notifyPendingChanged()
                                if (entryOwned) {
                                    uncertainOperationId = result.operationId
                                    notice = posLocalText(Res.string.pos_w18_cp_staging_uncertain_en, Res.string.pos_w18_cp_staging_uncertain_ar)
                                    markStaged()
                                }
                                if (owns()) {
                                    review = null; completed = null
                                    stagedNeedsPending = true
                                    refreshPending = true
                                }
                            }
                            is LocalStageResult.NotStaged -> if (owns()) unavailable(result.problem)
                        }
                    } },
                    enabled = ready(),
                )
                PosSecondaryButton(
                    text = posResolvedText(language, Res.string.pos_admin_save_separate_policy_receipt_request_en, Res.string.pos_admin_save_separate_policy_receipt_request_ar),
                    onClick = { runAction { markStaged ->
                        val result = gateway.stageReceipt(output.originalActionId)
                        currentCoroutineContext().ensureActive()
                        val entryOwned = entryOwns()
                        when (result) {
                            is LocalStageResult.Staged -> {
                                if (result.operation.action != LocalAction.PRICE_POLICY_RECEIVE ||
                                    result.operation.operationId != OperationId(output.originalActionId.value)) {
                                    if (owns()) unavailable(LocalServiceProblem.UNAVAILABLE)
                                    return@runAction
                                }
                                runtime.notifyPendingChanged()
                                if (entryOwned) {
                                    uncertainOperationId = null
                                    notice = posLocalText(Res.string.pos_admin_original_receipt_request_saved_expli_en, Res.string.pos_admin_original_receipt_request_saved_expli_ar)
                                    markStaged()
                                }
                                if (owns()) {
                                    review = null; completed = null
                                    stagedNeedsPending = true
                                    refreshPending = true
                                }
                            }
                            is LocalStageResult.Uncertain -> {
                                if (result.operationId != OperationId(output.originalActionId.value)) {
                                    if (owns()) unavailable(LocalServiceProblem.UNAVAILABLE)
                                    return@runAction
                                }
                                runtime.notifyPendingChanged()
                                if (entryOwned) {
                                    uncertainOperationId = result.operationId
                                    notice = posLocalText(Res.string.pos_w18_cp_staging_uncertain_en, Res.string.pos_w18_cp_staging_uncertain_ar)
                                    markStaged()
                                }
                                if (owns()) {
                                    review = null; completed = null
                                    stagedNeedsPending = true
                                    refreshPending = true
                                }
                            }
                            is LocalStageResult.NotStaged -> if (owns()) unavailable(result.problem)
                        }
                    } },
                    enabled = ready(),
                )
            }
        }
        if (editor == null && review == null && completed == null) status?.references?.let { references ->
            references.drop(page * 8).take(8).forEachIndexed { idx, ref ->
                val itemLabel = posResolvedText(
                    language,
                    Res.string.pos_w18_cp_price_policy_item_en,
                    Res.string.pos_w18_cp_price_policy_item_ar,
                    language.digits((page * 8 + idx + 1).toString()),
                )
                PosListCard(
                    title = itemLabel,
                    leadingGlyph = Glyph.WALLET,
                    onClick = {
                        runAction {
                            val result = gateway.review(ref.originalActionId)
                            currentCoroutineContext().ensureActive()
                            if (owns()) adopt(result, expectedOriginal = ref.originalActionId)
                        }
                    },
                    enabled = ready(),
                    statusPill = {
                        StatusPill(
                            text = language.text(ref.phase.authoringLabel()),
                            caution = ref.phase == CompanyBusinessPublicationPhase.SIGNING_INTENT,
                            info = ref.phase != CompanyBusinessPublicationPhase.SIGNING_INTENT,
                        )
                    },
                    infoDetailsTitle = itemLabel,
                    infoDetailsEntries = listOf(
                        PosTechnicalDetailEntry(posText(Res.string.pos_w18_cp_publication_ref_label_en, Res.string.pos_w18_cp_publication_ref_label_ar), ref.publicationId.value),
                        PosTechnicalDetailEntry(posText(Res.string.pos_w18_cp_entity_ref_label_en, Res.string.pos_w18_cp_entity_ref_label_ar), ref.entityId.value),
                        PosTechnicalDetailEntry(posText(Res.string.pos_w18_cp_action_ref_label_en, Res.string.pos_w18_cp_action_ref_label_ar), ref.originalActionId.value),
                    ),
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (page > 0) PosSecondaryButton(text = posResolvedText(language, Res.string.pos_admin_previous_en, Res.string.pos_admin_previous_ar), onClick = { if (ready()) page-- }, enabled = ready())
                if ((page + 1) * 8 < references.size) PosSecondaryButton(text = posResolvedText(language, Res.string.pos_admin_next_en, Res.string.pos_admin_next_ar), onClick = { if (ready()) page++ }, enabled = ready())
            }
        }
    }
}
