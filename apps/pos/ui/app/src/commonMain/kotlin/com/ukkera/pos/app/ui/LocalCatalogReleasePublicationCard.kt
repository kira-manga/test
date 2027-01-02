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
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.security.CompanyBusinessPublicationKind
import com.ukkera.pos.security.CompanyBusinessPublicationPhase
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import com.ukkera.pos.app.resources.*

/** The entry retains exact unsigned choices and original IDs, never credentials or native reviews. */
internal class LocalCatalogReleaseEntryDrafts {
    val lifetime = LocalConfigurationEntryLifetime()
    val editor = mutableStateOf<CatalogReleaseEditor?>(null)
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

/** Revision and predecessor are explicit retained observations, not editable branch/SKU counters. */
internal data class CatalogReleaseEditor(
    val publicationId: DomainId = DomainId.random(),
    val catalogId: String = "",
    val observedRevision: Revision? = null,
    val previous: LocalCatalogReleasePublicationReference? = null,
    val members: List<LocalCatalogReleaseMemberInput> = emptyList(),
    val frozenDraft: LocalCatalogReleasePublicationDraft? = null,
) {
    fun toDraft(): LocalCatalogReleasePublicationDraft = frozenDraft?.snapshot() ?: LocalCatalogReleasePublicationDraft(
        publicationId, DomainId(catalogId), requireNotNull(observedRevision), previous, members.toList())
}

@Composable
private fun CatalogReleaseMember(member: LocalCatalogReleaseMemberInput, position: Int) {
    Text(posText(Res.string.pos_admin_member_sku_revision_en, Res.string.pos_admin_member_sku_revision_ar, position, member.skuId.value, member.skuRevision.value))
    Text(posText(Res.string.pos_admin_sku_publication_en, Res.string.pos_admin_sku_publication_ar, member.publicationId.value))
    Text(posText(Res.string.pos_admin_exact_sku_canonical_content_sha_256_en, Res.string.pos_admin_exact_sku_canonical_content_sha_256_ar, member.contentDigest.value))
    Text(posText(Res.string.pos_admin_product_independent_revision_en, Res.string.pos_admin_product_independent_revision_ar, member.productId.value, member.productRevision.value))
}

@Composable
private fun CatalogReleasePreview(
    preview: LocalCatalogReleasePublicationPreview,
    extraEntries: List<PosTechnicalDetailEntry> = emptyList(),
) {
    val language = LocalAppLanguage.current
    val value = preview.definition
    HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                posText(Res.string.pos_admin_exact_complete_retained_catalog_rele_en, Res.string.pos_admin_exact_complete_retained_catalog_rele_ar),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            Wave18InfoDetailsButton(
                title = posText(Res.string.pos_w17_cp_tech_signing_title_en, Res.string.pos_w17_cp_tech_signing_title_ar),
                subtitle = posText(Res.string.pos_w17_cp_tech_signing_sub_en, Res.string.pos_w17_cp_tech_signing_sub_ar),
                entries = listOf(
                    PosTechnicalDetailEntry(posText(Res.string.pos_admin_company_en, Res.string.pos_admin_company_ar, ""), preview.companyId.value),
                    PosTechnicalDetailEntry(posText(Res.string.pos_admin_stable_catalog_en, Res.string.pos_admin_stable_catalog_ar, ""), value.catalogId.value),
                    PosTechnicalDetailEntry(posText(Res.string.pos_admin_release_publication_independent_revi_en, Res.string.pos_admin_release_publication_independent_revi_ar, value.publicationId.value, value.revision.value), "${value.publicationId.value} / ${value.revision.value}"),
                ) + extraEntries,
                extraContent = {
                    value.previous?.let { previous ->
                        Text(posResolvedText(language, Res.string.pos_admin_previous_catalog_publication_revisio_en, Res.string.pos_admin_previous_catalog_publication_revisio_ar, previous.catalogId.value, previous.publicationId.value, previous.revision.value), style = MaterialTheme.typography.bodySmall)
                        Text(posResolvedText(language, Res.string.pos_admin_previous_exact_canonical_content_sha_en, Res.string.pos_admin_previous_exact_canonical_content_sha_ar, previous.contentDigest.value), style = MaterialTheme.typography.bodySmall)
                    } ?: Text(posText(Res.string.pos_admin_actual_native_revision_0_genesis_no_en, Res.string.pos_admin_actual_native_revision_0_genesis_no_ar), style = MaterialTheme.typography.bodySmall)
                    Text(posText(Res.string.pos_admin_all_ordered_members_follow_none_is_i_en, Res.string.pos_admin_all_ordered_members_follow_none_is_i_ar, value.members.size), style = MaterialTheme.typography.labelMedium)
                    value.members.forEachIndexed { index, member -> CatalogReleaseMember(member, index + 1) }
                },
            )
        }
        Wave17SummaryRow(
            label = posText(Res.string.pos_w17_cp_release_version_en, Res.string.pos_w17_cp_release_version_ar),
            value = "#${language.digits(value.revision.value.toString())}",
        )
        Wave17SummaryRow(
            label = posText(Res.string.pos_w17_cp_release_members_count_en, Res.string.pos_w17_cp_release_members_count_ar),
            value = language.digits(value.members.size.toString()),
        )
        Wave17SummaryRow(
            label = posText(Res.string.pos_w17_cp_summary_label_en, Res.string.pos_w17_cp_summary_label_ar),
            value = value.previous?.let { prev ->
                posText(
                    Res.string.pos_w17_cp_release_follows_en,
                    Res.string.pos_w17_cp_release_follows_ar,
                    language.digits(prev.revision.value.toString()),
                )
            } ?: posText(Res.string.pos_w17_cp_release_genesis_en, Res.string.pos_w17_cp_release_genesis_ar),
        )
    }
}

private fun CompanyBusinessPublicationPhase.releaseLabel(): LocalText = when (this) {
    CompanyBusinessPublicationPhase.PREPARED -> posLocalText(Res.string.pos_admin_prepared_en, Res.string.pos_admin_prepared_ar)
    CompanyBusinessPublicationPhase.SIGNING_INTENT -> posLocalText(Res.string.pos_admin_signing_outcome_uncertain_en, Res.string.pos_admin_signing_outcome_uncertain_ar)
    CompanyBusinessPublicationPhase.COMPLETED -> posLocalText(Res.string.pos_admin_signing_completed_en, Res.string.pos_admin_signing_completed_ar)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalCatalogReleasePublicationCard(runtime: UkkeraRuntime, token: NavigationToken,
    drafts: LocalCatalogReleaseEntryDrafts, parentReady: Boolean, mayStartNew: Boolean,
    guardChanged: (draft: Boolean, working: Boolean) -> Unit, employeeAccessDenied: () -> Unit,
    activationStaged: (NavigationToken) -> Unit,
    workHost: PublicationCardWorkHost? = null) {
    val session = runtime.localSessionFor(token) ?: return
    val presentation by runtime.presentation.collectAsState()
    val attachment = presentation.localAttachment
    val identity = drafts.lifetime.identity
    val gateway = remember(session, attachment) { session.companyCatalog.releases }
    val language = LocalAppLanguage.current
    if (!gateway.configured) {
        Notice(posResolvedText(language, Res.string.pos_admin_native_company_catalog_release_autho_en, Res.string.pos_admin_native_company_catalog_release_autho_ar), info = true)
        return
    }
    val fallbackScope = rememberCoroutineScope()
    val effectiveWorkHost = workHost ?: remember(fallbackScope) { PublicationCardWorkHost(fallbackScope) }
    val cardWorkKey = "catalog-release"
    val hostWorking by effectiveWorkHost.isWorking(cardWorkKey).collectAsState()
    val latestToken by rememberUpdatedState(token)
    val latestParent by rememberUpdatedState(parentReady)
    val latestMayStart by rememberUpdatedState(mayStartNew)
    val latestGuard by rememberUpdatedState(guardChanged)
    val latestDenied by rememberUpdatedState(employeeAccessDenied)
    val latestStaged by rememberUpdatedState(activationStaged)
    var alive by remember(session, token.entryId, attachment, identity) { mutableStateOf(true) }
    var generation by remember(session, token.entryId, attachment, identity) { mutableLongStateOf(0L) }
    var localWorking by remember(session, token.entryId, attachment, identity) { mutableStateOf(false) }
    var criticalWorking by remember(session, token.entryId, attachment, identity) { mutableStateOf(false) }
    val working = localWorking || hostWorking
    var work by remember(session, token.entryId, attachment, identity) { mutableStateOf<Job?>(null) }
    var status by remember(session, token.entryId, attachment, identity) { mutableStateOf<LocalCatalogReleasePublicationStatus?>(null) }
    var statusRequested by remember(session, token.entryId, attachment, identity) { mutableStateOf(drafts.lifetime.accessDenied) }
    var review by remember(session, token.entryId, attachment, identity) { mutableStateOf<LocalCatalogReleasePublicationReview?>(null) }
    var completed by remember(session, token.entryId, attachment, identity) { mutableStateOf<LocalCatalogReleasePublicationCompleted?>(null) }
    var problem by remember(session, token.entryId, attachment, identity) {
        mutableStateOf<LocalServiceProblem?>(LocalServiceProblem.DENIED.takeIf { drafts.lifetime.accessDenied })
    }
    var rejectionNotice by remember(session, token.entryId, attachment, identity) { mutableStateOf<LocalText?>(null) }
    var headLogin by remember(session, token.entryId, attachment, identity) { mutableStateOf("") }
    var headSecret by remember(session, token.entryId, attachment, identity) { mutableStateOf("") }
    var exactApproved by remember(session, token.entryId, attachment, identity) { mutableStateOf(false) }
    var page by remember(session, token.entryId, attachment, identity) { mutableIntStateOf(0) }
    var memberPage by remember(session, token.entryId, attachment, identity) { mutableIntStateOf(0) }
    var refreshPending by remember(session, token.entryId, attachment, identity) { mutableStateOf(false) }
    var stagedNeedsPending by remember(session, token.entryId, attachment, identity) { mutableStateOf(false) }
    var editor by drafts.editor
    var original by drafts.retainedActionId
    var approvalHeld by drafts.approvalHeld
    var notice by drafts.notice
    var uncertainOperationId by drafts.uncertainOperationId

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
    fun adopt(result: LocalCatalogReleasePublicationResult, expectedOriginal: DomainId? = null,
        expectedDraft: LocalCatalogReleasePublicationDraft? = null) {
        val preview = when (result) {
            is LocalCatalogReleasePublicationResult.Review -> result.review.preview
            is LocalCatalogReleasePublicationResult.Completed -> result.publication.preview
            is LocalCatalogReleasePublicationResult.Unavailable -> null
        }
        val actionId = when (result) {
            is LocalCatalogReleasePublicationResult.Review -> result.review.displayAction.originalActionId
            is LocalCatalogReleasePublicationResult.Completed -> result.publication.originalActionId
            is LocalCatalogReleasePublicationResult.Unavailable -> null
        }
        if (preview != null && (preview.companyId != session.display.companyId ||
                expectedDraft != null && preview.definition != expectedDraft ||
                expectedOriginal != null && actionId != expectedOriginal)) {
            unavailable(LocalServiceProblem.UNAVAILABLE); return
        }
        if (result is LocalCatalogReleasePublicationResult.Review) {
            val proposal = result.review.displayAction.proposal
            val definition = result.review.preview.definition
            if (proposal.kind != CompanyBusinessPublicationKind.CATALOG_RELEASE_V1 ||
                proposal.company.companyId != result.review.preview.companyId ||
                proposal.publicationId != definition.publicationId || proposal.entityId != definition.catalogId) {
                unavailable(LocalServiceProblem.UNAVAILABLE); return
            }
        }
        when (result) {
            is LocalCatalogReleasePublicationResult.Review -> {
                original = result.review.displayAction.originalActionId
                review = result.review; completed = null; editor = null
                headLogin = result.review.displayAction.headLogin; headSecret = ""; exactApproved = false
                rejectionNotice = null
                // Only successful native PREPARED re-review permits another explicit approval.
                approvalHeld = false
            }
            is LocalCatalogReleasePublicationResult.Completed -> {
                original = result.publication.originalActionId
                completed = result.publication; review = null; editor = null
                headLogin = ""; headSecret = ""; exactApproved = false; approvalHeld = true
                uncertainOperationId = null; rejectionNotice = null
                notice = posLocalText(Res.string.pos_admin_company_release_signing_is_complete_en, Res.string.pos_admin_company_release_signing_is_complete_ar)
            }
            is LocalCatalogReleasePublicationResult.Unavailable -> unavailable(result.problem, result.nativeReason)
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
    fun readStatus(catalogId: DomainId? = null, bindEditor: Boolean = false) {
        if (runAction(critical = false, statusRead = true) {
            val result = gateway.status(catalogId)
            currentCoroutineContext().ensureActive()
            if (owns()) when (result) {
                is LocalCatalogReleasePublicationStatusResult.Available -> {
                    val references = result.status.references
                    val source = result.status.source
                    if (references.size > 256 || references.any { it.kind != CompanyBusinessPublicationKind.CATALOG_RELEASE_V1 } ||
                        references.map { it.originalActionId }.distinct().size != references.size ||
                        references.map { it.publicationId }.distinct().size != references.size ||
                        (catalogId == null) != (source == null) || source != null && (source.catalogId != catalogId ||
                            source.members.size > 256 || source.members.map { it.member.skuId }.distinct().size != source.members.size ||
                            source.members.map { it.member.publicationId }.distinct().size != source.members.size)) {
                        status = null; unavailable(LocalServiceProblem.UNAVAILABLE)
                    } else {
                        status = result.status; page = 0; memberPage = 0; drafts.lifetime.accessObserved()
                        val input = editor
                        if (bindEditor && source != null && input != null && input.frozenDraft == null && input.catalogId == source.catalogId.value) {
                            // Explicit source loading starts a new unsaved selection. It cannot
                            // change the immutable proposal after native retention was requested.
                            editor = input.copy(observedRevision = source.nextRevision, previous = source.previous, members = emptyList())
                            notice = posLocalText(Res.string.pos_admin_exact_native_sequence_and_protected_en, Res.string.pos_admin_exact_native_sequence_and_protected_ar)
                        }
                    }
                }
                is LocalCatalogReleasePublicationStatusResult.Unavailable -> {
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
            glyph = Glyph.BOX,
            title = posText(Res.string.pos_w17_cp_release_title_en, Res.string.pos_w17_cp_release_title_ar),
            subtitle = posText(Res.string.pos_w17_cp_release_sub_en, Res.string.pos_w17_cp_release_sub_ar),
        )
        PosFixedProgressSlot(visible = working || loadingStatus)
        problem?.let { Notice(localProblem(it), caution = true, screen = "catalog.release", code = "POS-CAT-005") }
        rejectionNotice?.let {
            Notice(
                language.text(it),
                caution = true,
                code = "POS-CAT-030",
                screen = "catalog.release",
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
                    Notice(language.text(noticeText), info = true, screen = "catalog.release", modifier = Modifier.weight(1f))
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
                Notice(language.text(noticeText), info = true, screen = "catalog.release")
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
                    text = posText(Res.string.pos_admin_enter_a_catalog_id_to_inspect_releas_en, Res.string.pos_admin_enter_a_catalog_id_to_inspect_releas_ar),
                    glyph = Glyph.PLUS,
                    onClick = {
                        if (ready() && editor == null && review == null && completed == null) {
                            editor = CatalogReleaseEditor(catalogId = DomainId.random().value); original = null; approvalHeld = false; notice = null; uncertainOperationId = null; stagedNeedsPending = false; syncGuard()
                        }
                    },
                    enabled = ready(),
                )
            }
            PosSecondaryButton(
                text = posText(Res.string.pos_admin_refresh_current_access_retained_rele_en, Res.string.pos_admin_refresh_current_access_retained_rele_ar),
                glyph = Glyph.REFRESH,
                onClick = { readStatus() },
                enabled = ready(),
            )
        }
        editor?.let { input ->
            fun editingCurrent(): Boolean = ready() && editor === input && input.frozenDraft == null
            val editable = editingCurrent()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    posText(Res.string.pos_w18_cp_release_draft_header_en, Res.string.pos_w18_cp_release_draft_header_ar),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                Wave18InfoDetailsButton(
                    title = posText(Res.string.pos_w18_cp_manual_ids_btn_en, Res.string.pos_w18_cp_manual_ids_btn_ar),
                    subtitle = posText(Res.string.pos_w18_cp_manual_ids_sub_en, Res.string.pos_w18_cp_manual_ids_sub_ar),
                    entries = listOf(
                        PosTechnicalDetailEntry(posText(Res.string.pos_admin_stable_catalog_en, Res.string.pos_admin_stable_catalog_ar, ""), input.catalogId),
                        PosTechnicalDetailEntry(posText(Res.string.pos_w18_cp_publication_ref_label_en, Res.string.pos_w18_cp_publication_ref_label_ar), input.publicationId.value),
                    ),
                    extraContent = {
                        OutlinedTextField(input.catalogId, onValueChange = {
                            if (editingCurrent() && it.length <= 36) {
                                editor = input.copy(catalogId = it, observedRevision = null, previous = null, members = emptyList())
                                status = status?.copy(source = null); syncGuard()
                            }
                        }, enabled = editable, singleLine = true,
                            label = { Text(posText(Res.string.pos_admin_stable_existing_new_catalog_id_expli_en, Res.string.pos_admin_stable_existing_new_catalog_id_expli_ar)) },
                            modifier = Modifier.fillMaxWidth())
                        PosSecondaryButton(
                            text = posText(Res.string.pos_w12_b3_regenerate_id_en, Res.string.pos_w12_b3_regenerate_id_ar),
                            glyph = Glyph.REFRESH,
                            onClick = {
                                if (editingCurrent()) {
                                    editor = input.copy(catalogId = DomainId.random().value, observedRevision = null, previous = null, members = emptyList())
                                    status = status?.copy(source = null); syncGuard()
                                }
                            },
                            enabled = editable,
                        )
                    },
                )
            }
            Notice(posResolvedText(language, Res.string.pos_admin_entering_a_catalog_id_is_only_unsign_en, Res.string.pos_admin_entering_a_catalog_id_is_only_unsign_ar), info = true, screen = "catalog.release")
            PosSecondaryButton(
                text = posResolvedText(language, Res.string.pos_admin_load_exact_native_release_sequence_a_en, Res.string.pos_admin_load_exact_native_release_sequence_a_ar),
                glyph = Glyph.REFRESH,
                onClick = {
                    if (editingCurrent()) {
                        val id = try { DomainId(input.catalogId) } catch (_: IllegalArgumentException) { unavailable(LocalServiceProblem.INVALID_INPUT); null }
                        if (id != null) readStatus(id, bindEditor = true)
                    }
                },
                enabled = editable,
            )
            input.observedRevision?.let { revision ->
                HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Wave17SummaryRow(
                                label = posText(Res.string.pos_w17_cp_release_version_en, Res.string.pos_w17_cp_release_version_ar),
                                value = "#${language.digits(revision.value.toString())}",
                            )
                            Wave17SummaryRow(
                                label = posText(Res.string.pos_w17_cp_summary_label_en, Res.string.pos_w17_cp_summary_label_ar),
                                value = input.previous?.let { prev ->
                                    posText(Res.string.pos_w17_cp_release_follows_en, Res.string.pos_w17_cp_release_follows_ar, language.digits(prev.revision.value.toString()))
                                } ?: posText(Res.string.pos_w17_cp_release_genesis_en, Res.string.pos_w17_cp_release_genesis_ar),
                            )
                        }
                        input.previous?.let { previous ->
                            Wave18InfoDetailsButton(
                                title = posText(Res.string.pos_w17_cp_tech_signing_title_en, Res.string.pos_w17_cp_tech_signing_title_ar),
                                entries = listOf(
                                    PosTechnicalDetailEntry(posText(Res.string.pos_w18_cp_publication_ref_label_en, Res.string.pos_w18_cp_publication_ref_label_ar), previous.publicationId.value),
                                    PosTechnicalDetailEntry(posText(Res.string.pos_w17_cp_release_version_en, Res.string.pos_w17_cp_release_version_ar), previous.revision.value.toString()),
                                    PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_admin_exact_release_content_digest_en, Res.string.pos_admin_exact_release_content_digest_ar, ""), previous.contentDigest.value),
                                ),
                            )
                        }
                    }
                }
            }
            val source = status?.source?.takeIf { it.catalogId.value == input.catalogId }
            if (source != null && input.frozenDraft == null) {
                source.active?.let { active ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill(
                            text = posText(
                                Res.string.pos_w18_cp_active_release_badge_en,
                                Res.string.pos_w18_cp_active_release_badge_ar,
                                language.digits(active.revision.value.toString()),
                            ),
                            info = true,
                        )
                        Wave18InfoDetailsButton(
                            title = posText(Res.string.pos_w17_cp_tech_signing_title_en, Res.string.pos_w17_cp_tech_signing_title_ar),
                            entries = listOf(
                                PosTechnicalDetailEntry(posText(Res.string.pos_w18_cp_publication_ref_label_en, Res.string.pos_w18_cp_publication_ref_label_ar), active.publicationId.value),
                                PosTechnicalDetailEntry(posText(Res.string.pos_w17_cp_release_version_en, Res.string.pos_w17_cp_release_version_ar), active.revision.value.toString()),
                            ),
                            extraContent = {
                                Text(posResolvedText(language, Res.string.pos_admin_current_active_release_release_revis_en, Res.string.pos_admin_current_active_release_release_revis_ar, active.publicationId.value, active.revision.value, source.activeStorageRevision?.value), style = MaterialTheme.typography.bodySmall, color = Muted)
                            },
                        )
                    }
                }
                    ?: Notice((if (source.activeStorageRevision == null) posResolvedText(language, Res.string.pos_admin_the_protected_read_proved_no_active_en, Res.string.pos_admin_the_protected_read_proved_no_active_ar) else posResolvedText(language, Res.string.pos_admin_the_retained_active_pointer_exists_b_en, Res.string.pos_admin_the_retained_active_pointer_exists_b_ar)), info = source.activeStorageRevision == null, caution = source.activeStorageRevision != null, screen = "catalog.release", code = "POS-CAT-004")
                Text(posResolvedText(language, Res.string.pos_admin_only_authenticated_completed_origina_en, Res.string.pos_admin_only_authenticated_completed_origina_ar))
                source.members.drop(memberPage * 8).take(8).forEach { choice ->
                    val selected = input.members.any { it.skuId == choice.member.skuId }
                    HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(isolateIdentifiersInRtl(language.text(choice.skuNames) + " · " + choice.skuCode, language), style = MaterialTheme.typography.titleSmall)
                                Text(posResolvedText(language, Res.string.pos_admin_product_en, Res.string.pos_admin_product_ar) + language.text(choice.productNames), style = MaterialTheme.typography.bodySmall, color = Muted)
                            }
                            Wave18InfoDetailsButton(
                                title = posText(Res.string.pos_w17_cp_tech_signing_title_en, Res.string.pos_w17_cp_tech_signing_title_ar),
                                entries = listOf(
                                    PosTechnicalDetailEntry(
                                        posText(Res.string.pos_w18_cp_entity_ref_label_en, Res.string.pos_w18_cp_entity_ref_label_ar),
                                        posResolvedText(language, Res.string.pos_w18_cp_id_rev_en, Res.string.pos_w18_cp_id_rev_ar, choice.member.skuId.value, language.digits(choice.member.skuRevision.value.toString())),
                                    ),
                                    PosTechnicalDetailEntry(posText(Res.string.pos_w18_cp_publication_ref_label_en, Res.string.pos_w18_cp_publication_ref_label_ar), choice.member.publicationId.value),
                                    PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_admin_exact_release_content_digest_en, Res.string.pos_admin_exact_release_content_digest_ar, ""), choice.member.contentDigest.value),
                                    PosTechnicalDetailEntry(
                                        posText(Res.string.pos_admin_product_en, Res.string.pos_admin_product_ar).trim(),
                                        posResolvedText(language, Res.string.pos_w18_cp_id_rev_en, Res.string.pos_w18_cp_id_rev_ar, choice.member.productId.value, language.digits(choice.member.productRevision.value.toString())),
                                    ),
                                ),
                            )
                        }
                        PosSecondaryButton(
                            text = if (selected) posResolvedText(language, Res.string.pos_admin_already_selected_en, Res.string.pos_admin_already_selected_ar) else posResolvedText(language, Res.string.pos_admin_append_this_exact_member_en, Res.string.pos_admin_append_this_exact_member_ar),
                            onClick = {
                                if (editingCurrent() && status?.source === source &&
                                    input.members.none { it.skuId == choice.member.skuId } && input.members.size < 64) {
                                    editor = input.copy(members = input.members.toList() + choice.member); syncGuard()
                                }
                            },
                            enabled = editable && !selected && input.members.size < 64,
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (memberPage > 0) PosSecondaryButton(text = posResolvedText(language, Res.string.pos_admin_previous_member_choices_en, Res.string.pos_admin_previous_member_choices_ar), onClick = { if (ready()) memberPage-- }, enabled = ready())
                    if ((memberPage + 1) * 8 < source.members.size) PosSecondaryButton(text = posResolvedText(language, Res.string.pos_admin_next_member_choices_en, Res.string.pos_admin_next_member_choices_ar), onClick = { if (ready()) memberPage++ }, enabled = ready())
                }
                if (source.members.isEmpty()) Notice(posResolvedText(language, Res.string.pos_admin_no_qualified_current_member_is_avail_en, Res.string.pos_admin_no_qualified_current_member_is_avail_ar), info = true)
            }
            Text(posResolvedText(language, Res.string.pos_admin_selected_complete_manifest_64_in_thi_en, Res.string.pos_admin_selected_complete_manifest_64_in_thi_ar, input.members.size), style = MaterialTheme.typography.titleSmall)
            input.members.forEachIndexed { index, member ->
                val matchedChoice = source?.members?.firstOrNull { it.member.skuId == member.skuId }
                val compactTitle = matchedChoice?.let {
                    isolateIdentifiersInRtl("${language.digits((index + 1).toString())}. ${language.text(it.skuNames)} · ${it.skuCode}", language)
                }
                    ?: posResolvedText(language, Res.string.pos_w12_b3_member_compact_en, Res.string.pos_w12_b3_member_compact_ar, index + 1, member.skuRevision.value.toString())
                HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(compactTitle, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        if (input.frozenDraft == null) {
                            Wave18InfoDetailsButton(
                                title = posText(Res.string.pos_w17_cp_tech_signing_title_en, Res.string.pos_w17_cp_tech_signing_title_ar),
                                entries = listOf(
                                    PosTechnicalDetailEntry(
                                        posText(Res.string.pos_w18_cp_entity_ref_label_en, Res.string.pos_w18_cp_entity_ref_label_ar),
                                        posResolvedText(language, Res.string.pos_w18_cp_id_rev_en, Res.string.pos_w18_cp_id_rev_ar, member.skuId.value, language.digits(member.skuRevision.value.toString())),
                                    ),
                                    PosTechnicalDetailEntry(posText(Res.string.pos_w18_cp_publication_ref_label_en, Res.string.pos_w18_cp_publication_ref_label_ar), member.publicationId.value),
                                    PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_admin_exact_release_content_digest_en, Res.string.pos_admin_exact_release_content_digest_ar, ""), member.contentDigest.value),
                                    PosTechnicalDetailEntry(
                                        posText(Res.string.pos_admin_product_en, Res.string.pos_admin_product_ar).trim(),
                                        posResolvedText(language, Res.string.pos_w18_cp_id_rev_en, Res.string.pos_w18_cp_id_rev_ar, member.productId.value, language.digits(member.productRevision.value.toString())),
                                    ),
                                ),
                            )
                        }
                    }
                    // Preserve exact member coordinate rows verbatim when frozen (CatalogReleaseFrozenRenderedSlicesTest.csr002).
                    if (input.frozenDraft != null) {
                        CatalogReleaseMember(member, index + 1)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosSecondaryButton(text = posResolvedText(language, Res.string.pos_admin_move_earlier_en, Res.string.pos_admin_move_earlier_ar), onClick = {
                            if (editingCurrent() && index > 0) {
                                val ordered = input.members.toMutableList()
                                ordered[index] = ordered[index - 1]; ordered[index - 1] = member
                                editor = input.copy(members = ordered.toList()); syncGuard()
                            }
                        }, enabled = editable && index > 0)
                        PosSecondaryButton(text = posResolvedText(language, Res.string.pos_admin_remove_member_en, Res.string.pos_admin_remove_member_ar), onClick = {
                            if (editingCurrent()) { editor = input.copy(members = input.members.filterIndexed { position, _ -> position != index }); syncGuard() }
                        }, enabled = editable)
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PosPrimaryButton(
                    text = if (input.frozenDraft != null) posResolvedText(language, Res.string.pos_admin_retry_the_same_exact_proposal_recove_en, Res.string.pos_admin_retry_the_same_exact_proposal_recove_ar) else posResolvedText(language, Res.string.pos_admin_retain_exact_complete_release_and_re_en, Res.string.pos_admin_retain_exact_complete_release_and_re_ar),
                    glyph = Glyph.CHECK,
                    onClick = {
                        if (ready() && editor === input && (input.frozenDraft != null || latestMayStart && status?.mayPrepare == true)) {
                            val draft = try { input.toDraft() } catch (_: IllegalArgumentException) { unavailable(LocalServiceProblem.INVALID_INPUT); null }
                            if (draft != null) {
                                editor = input.copy(frozenDraft = draft.snapshot())
                                runAction {
                                    val result = gateway.prepare(draft)
                                    currentCoroutineContext().ensureActive()
                                    if (owns()) adopt(result, expectedDraft = draft)
                                }
                            }
                        }
                    },
                    enabled = ready() && (input.frozenDraft != null || mayStartNew && status?.mayPrepare == true &&
                        input.observedRevision != null && input.members.size in 1..64),
                )
                PosSecondaryButton(
                    text = posResolvedText(language, Res.string.pos_admin_dismiss_unsigned_input_preserve_any_en, Res.string.pos_admin_dismiss_unsigned_input_preserve_any_ar),
                    onClick = { if (ready() && editor === input) { editor = null; syncGuard() } },
                    enabled = ready(),
                )
            }
            if (input.frozenDraft != null) Notice(posResolvedText(language, Res.string.pos_admin_the_release_sequence_predecessor_and_en, Res.string.pos_admin_the_release_sequence_predecessor_and_ar), info = true)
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
                PosSecondaryButton(text = posResolvedText(language, Res.string.pos_admin_re_read_original_review_en, Res.string.pos_admin_re_read_original_review_ar), onClick = { if (original == id) runAction {
                    val result = gateway.review(id); currentCoroutineContext().ensureActive(); if (owns()) adopt(result, expectedOriginal = id)
                } }, enabled = ready())
                PosSecondaryButton(text = posResolvedText(language, Res.string.pos_admin_recover_original_signing_output_en, Res.string.pos_admin_recover_original_signing_output_ar), onClick = { if (original == id) runAction {
                    val result = gateway.completed(id); currentCoroutineContext().ensureActive(); if (owns()) adopt(result, expectedOriginal = id)
                } }, enabled = ready())
            }
        }
        review?.let { exact ->
            CatalogReleasePreview(exact.preview)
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
                                PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_admin_exact_release_content_digest_en, Res.string.pos_admin_exact_release_content_digest_ar, ""), exact.displayAction.proposal.contentDigest.value),
                            ),
                        )
                    },
                )
                if (approvalHeld) Notice(posResolvedText(language, Res.string.pos_admin_approval_was_attempted_recover_or_re_en, Res.string.pos_admin_approval_was_attempted_recover_or_re_ar), caution = true, code = "POS-CAT-001", screen = "catalog.release.publication.card")
                Wave17ResponsivePair(
                    first = {
                        OutlinedTextField(
                            headLogin,
                            { if (ready() && review === exact && !approvalHeld && it.length <= 96) headLogin = it },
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
                            onValueChange = { if (ready() && review === exact && !approvalHeld && it.length <= 4096) headSecret = it },
                            label = posText(Res.string.pos_admin_head_password_transient_en, Res.string.pos_admin_head_password_transient_ar),
                            enabled = ready() && !approvalHeld,
                        )
                    },
                )
                ConfirmRow(posResolvedText(language, Res.string.pos_admin_i_reviewed_all_exact_ordered_member_en, Res.string.pos_admin_i_reviewed_all_exact_ordered_member_ar), exactApproved, ready() && !approvalHeld) {
                    if (ready() && review === exact && !approvalHeld) exactApproved = it
                }
                PosPrimaryButton(
                    text = posResolvedText(language, Res.string.pos_admin_authenticate_head_and_sign_exact_com_en, Res.string.pos_admin_authenticate_head_and_sign_exact_com_ar),
                    glyph = Glyph.SHIELD,
                    onClick = {
                        if (ready() && review === exact && !approvalHeld && exactApproved && headLogin.isNotBlank() && headSecret.isNotEmpty()) {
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
            CatalogReleasePreview(
                preview = output.preview,
                extraEntries = listOf(
                    PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_admin_original_root_fingerprint_en, Res.string.pos_admin_original_root_fingerprint_ar, ""), output.rootFingerprint),
                ),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PosPrimaryButton(
                    text = posText(Res.string.pos_w12_b3_activate_now_en, Res.string.pos_w12_b3_activate_now_ar),
                    glyph = Glyph.CHECK,
                    onClick = { if (completed === output) runAction { markStaged ->
                        val result = gateway.stageActivation(output.originalActionId)
                        currentCoroutineContext().ensureActive()
                        val entryOwned = entryOwns()
                        when (result) {
                            is LocalStageResult.Staged -> {
                                if (result.operation.action != LocalAction.CATALOG_RELEASE_ACTIVATE ||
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
                    text = posResolvedText(language, Res.string.pos_admin_save_separate_exact_release_activati_en, Res.string.pos_admin_save_separate_exact_release_activati_ar),
                    onClick = { if (completed === output) runAction { markStaged ->
                        val result = gateway.stageActivation(output.originalActionId)
                        currentCoroutineContext().ensureActive()
                        val entryOwned = entryOwns()
                        when (result) {
                            is LocalStageResult.Staged -> {
                                if (result.operation.action != LocalAction.CATALOG_RELEASE_ACTIVATE ||
                                    result.operation.operationId != OperationId(output.originalActionId.value)) {
                                    if (owns()) unavailable(LocalServiceProblem.UNAVAILABLE)
                                    return@runAction
                                }
                                runtime.notifyPendingChanged()
                                if (entryOwned) {
                                    uncertainOperationId = null
                                    notice = posLocalText(Res.string.pos_admin_original_activation_request_saved_re_en, Res.string.pos_admin_original_activation_request_saved_re_ar)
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
                val releaseLabel = posResolvedText(
                    language,
                    Res.string.pos_w18_cp_release_item_en,
                    Res.string.pos_w18_cp_release_item_ar,
                    language.digits((page * 8 + idx + 1).toString()),
                )
                PosListCard(
                    title = releaseLabel,
                    leadingGlyph = Glyph.BOX,
                    onClick = {
                        if (ready() && editor == null && review == null && completed == null && status?.references?.contains(ref) == true) {
                            // The selected actual native identity survives an unavailable review.
                            original = ref.originalActionId
                            approvalHeld = ref.phase != CompanyBusinessPublicationPhase.PREPARED
                            headLogin = ""; headSecret = ""; exactApproved = false; notice = null; rejectionNotice = null; uncertainOperationId = null
                            runAction {
                                val result = gateway.review(ref.originalActionId)
                                currentCoroutineContext().ensureActive()
                                if (owns()) adopt(result, expectedOriginal = ref.originalActionId)
                            }
                        }
                    },
                    enabled = ready(),
                    statusPill = {
                        StatusPill(
                            text = language.text(ref.phase.releaseLabel()),
                            caution = ref.phase == CompanyBusinessPublicationPhase.SIGNING_INTENT,
                            info = ref.phase != CompanyBusinessPublicationPhase.SIGNING_INTENT,
                        )
                    },
                    infoDetailsTitle = releaseLabel,
                    infoDetailsEntries = listOf(
                        PosTechnicalDetailEntry(posText(Res.string.pos_w18_cp_publication_ref_label_en, Res.string.pos_w18_cp_publication_ref_label_ar), ref.publicationId.value),
                        PosTechnicalDetailEntry(posText(Res.string.pos_w18_cp_entity_ref_label_en, Res.string.pos_w18_cp_entity_ref_label_ar), ref.entityId.value),
                        PosTechnicalDetailEntry(posText(Res.string.pos_w18_cp_action_ref_label_en, Res.string.pos_w18_cp_action_ref_label_ar), ref.originalActionId.value),
                    ),
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (page > 0) PosSecondaryButton(text = posResolvedText(language, Res.string.pos_admin_previous_releases_en, Res.string.pos_admin_previous_releases_ar), onClick = { if (ready()) page-- }, enabled = ready())
                if ((page + 1) * 8 < references.size) PosSecondaryButton(text = posResolvedText(language, Res.string.pos_admin_next_releases_en, Res.string.pos_admin_next_releases_ar), onClick = { if (ready()) page++ }, enabled = ready())
            }
        }
    }
}
