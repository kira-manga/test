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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.NavigationToken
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

/** Entry-owned unsigned input and original coordinates; private native reviews never survive renewal. */
internal class LocalReturnRightsEntryDrafts {
    val lifetime = LocalConfigurationEntryLifetime()
    val editor = mutableStateOf<ReturnRightsEditor?>(null)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalReturnRightsPublicationCard(runtime: UkkeraRuntime, token: NavigationToken,
    drafts: LocalReturnRightsEntryDrafts, parentReady: Boolean, mayStartNew: Boolean,
    guardChanged: (draft: Boolean, working: Boolean) -> Unit, employeeAccessDenied: () -> Unit,
    activationStaged: (NavigationToken) -> Unit,
    workHost: PublicationCardWorkHost? = null) {
    val session = runtime.localSessionFor(token) ?: return
    val presentation by runtime.presentation.collectAsState()
    val attachment = presentation.localAttachment
    val identity = drafts.lifetime.identity
    val gateway = remember(session, attachment) { session.companyCatalog.returnRights }
    val language = LocalAppLanguage.current
    if (!gateway.configured) {
        Notice(posResolvedText(language, Res.string.pos_admin_native_return_rights_authoring_is_un_en, Res.string.pos_admin_native_return_rights_authoring_is_un_ar), info = true)
        return
    }
    val fallbackScope = rememberCoroutineScope()
    val effectiveWorkHost = workHost ?: remember(fallbackScope) { PublicationCardWorkHost(fallbackScope) }
    val cardWorkKey = "return-rights"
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
    val working = localWorking || hostWorking
    var work by remember(session, token.entryId, attachment, identity) { mutableStateOf<Job?>(null) }
    var status by remember(session, token.entryId, attachment, identity) { mutableStateOf<LocalReturnRightsPublicationStatus?>(null) }
    var statusRequested by remember(session, token.entryId, attachment, identity) { mutableStateOf(drafts.lifetime.accessDenied) }
    var review by remember(session, token.entryId, attachment, identity) { mutableStateOf<LocalReturnRightsPublicationReview?>(null) }
    var completed by remember(session, token.entryId, attachment, identity) { mutableStateOf<LocalReturnRightsPublicationCompleted?>(null) }
    var problem by remember(session, token.entryId, attachment, identity) {
        mutableStateOf<LocalServiceProblem?>(LocalServiceProblem.DENIED.takeIf { drafts.lifetime.accessDenied })
    }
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

    fun entryOwns(): Boolean = drafts.lifetime.isCurrent(identity) &&
        runtime.ownsLocalAttachment(session, latestToken, attachment)
    fun owns(): Boolean = alive && entryOwns()
    fun callbackCurrent(): Boolean = owns() && runtime.navigator.isCurrent(latestToken)
    fun ready(): Boolean = callbackCurrent() && !working && latestParent
    fun syncGuard() { if (owns()) latestGuard(drafts.hasDraft || review != null, working) }
    fun unavailable(value: LocalServiceProblem, native: SelfOwnedInstallationFailureV1? = null) {
        headSecret = ""; exactApproved = false
        if (value == LocalServiceProblem.DENIED && native != SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED) {
            latestDenied(); return
        }
        problem = value
        if (value == LocalServiceProblem.SESSION_ENDED) runtime.localSessionEnded(session)
    }
    fun adopt(result: LocalReturnRightsPublicationResult) {
        when (result) {
            is LocalReturnRightsPublicationResult.Review -> {
                original = result.review.displayAction.originalActionId
                review = result.review; completed = null; editor = null
                headLogin = result.review.displayAction.headLogin; headSecret = ""; exactApproved = false
                // A successful native PREPARED review, not a failure hint, permits a new explicit approval.
                approvalHeld = false
            }
            is LocalReturnRightsPublicationResult.Completed -> {
                original = result.publication.originalActionId
                completed = result.publication; review = null; editor = null
                headLogin = ""; headSecret = ""; exactApproved = false; approvalHeld = true
                uncertainOperationId = null
                notice = posLocalText(Res.string.pos_admin_company_signing_completed_employee_b_en, Res.string.pos_admin_company_signing_completed_employee_b_ar)
            }
            is LocalReturnRightsPublicationResult.Unavailable -> unavailable(result.problem, result.nativeReason)
        }
    }
    fun runAction(secret: CharArray? = null, statusRead: Boolean = false, body: suspend (markStaged: () -> Unit) -> Unit): Boolean {
        if (!(if (statusRead) owns() && runtime.navigator.isStructurallyCurrent(latestToken) && !working && latestParent else ready())) { secret?.fill('\u0000'); return false }
        val ticket = ++generation
        var stagedCompleted = false
        problem = null; localWorking = true; syncGuard()
        val launched = effectiveWorkHost.launch(
            cardKey = cardWorkKey,
            secret = secret,
            onFinally = {
                if (owns() && ticket == generation) {
                    headSecret = ""
                    if (secret != null) headLogin = ""
                    localWorking = false; work = null; syncGuard()
                    if (stagedCompleted || refreshPending) { refreshPending = false; latestStaged(runtime.navigator.token()) }
                } else if (!alive && entryOwns()) {
                    localWorking = false; work = null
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
            localWorking = false; syncGuard()
            return false
        }
        work = launched
        return true
    }
    fun readStatus() {
        if (runAction(statusRead = true) {
            val result = gateway.status()
            currentCoroutineContext().ensureActive()
            if (owns()) when (result) {
                is LocalReturnRightsPublicationStatusResult.Available -> {
                    status = result.status; page = 0; drafts.lifetime.accessObserved()
                }
                is LocalReturnRightsPublicationStatusResult.Unavailable -> {
                    status = null; unavailable(result.problem, result.nativeReason)
                }
            }
        }) statusRequested = true
    }
    fun retire() {
        alive = false; generation++
        val job = work; work = null
        headSecret = ""; headLogin = ""; exactApproved = false
        review = null; completed = null; status = null; refreshPending = false; localWorking = false
        effectiveWorkHost.cancel(cardWorkKey)
        job?.cancel()
    }
    fun detachOnScroll() {
        alive = false; generation++
        headSecret = ""; headLogin = ""; exactApproved = false
        review = null; completed = null; status = null; refreshPending = false; localWorking = false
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
                if (wasCurrent) latestGuard(drafts.hasDraft, effectiveWorkHost.isWorkingNow(cardWorkKey))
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
            glyph = Glyph.SHIELD,
            title = posText(Res.string.pos_w17_cp_return_title_en, Res.string.pos_w17_cp_return_title_ar),
            subtitle = posText(Res.string.pos_w17_cp_return_sub_en, Res.string.pos_w17_cp_return_sub_ar),
        )
        PosFixedProgressSlot(visible = working || loadingStatus)
        problem?.let { Notice(localProblem(it), caution = true, screen = "catalog.return_rights", code = "POS-CAT-020") }
        notice?.let { noticeText ->
            val pendingOp = uncertainOperationId
            if (pendingOp != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Notice(language.text(noticeText), info = true, screen = "catalog.return_rights", modifier = Modifier.weight(1f))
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
                Notice(language.text(noticeText), info = true, screen = "catalog.return_rights")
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
                    text = posText(Res.string.pos_admin_propose_documentary_policy_not_sign_en, Res.string.pos_admin_propose_documentary_policy_not_sign_ar),
                    glyph = Glyph.PLUS,
                    onClick = {
                        if (ready() && latestMayStart && status?.mayPrepare == true) {
                            editor = ReturnRightsEditor(policy = DomainId.random().value); original = null; approvalHeld = false; notice = null; uncertainOperationId = null; stagedNeedsPending = false; syncGuard()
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
            ReturnRightsEditorFields(input, ready() && !input.frozen) { changed ->
                if (ready() && editor?.frozen == false) { editor = changed; syncGuard() }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PosPrimaryButton(
                    text = if (input.frozen) posResolvedText(language, Res.string.pos_admin_retry_the_same_exact_proposal_recove_7413e2_en, Res.string.pos_admin_retry_the_same_exact_proposal_recove_7413e2_ar) else posResolvedText(language, Res.string.pos_admin_retain_exact_proposal_and_review_en, Res.string.pos_admin_retain_exact_proposal_and_review_ar),
                    glyph = Glyph.CHECK,
                    onClick = {
                        val draft = try { editor?.toDraft() } catch (_: IllegalArgumentException) { unavailable(LocalServiceProblem.INVALID_INPUT); null }
                        if (draft != null && ready() && latestMayStart && status?.mayPrepare == true) {
                            // Preserve the exact proposal whenever retention may have started, including cancellation.
                            editor = input.copy(frozen = true)
                            runAction {
                                val result = gateway.prepare(draft)
                                currentCoroutineContext().ensureActive()
                                if (owns()) adopt(result)
                            }
                        }
                    },
                    enabled = ready() && mayStartNew && status?.mayPrepare == true,
                )
                PosSecondaryButton(
                    text = posResolvedText(language, Res.string.pos_admin_dismiss_input_preserve_any_native_re_en, Res.string.pos_admin_dismiss_input_preserve_any_native_re_ar),
                    onClick = { if (ready()) { editor = null; syncGuard() } },
                    enabled = ready(),
                )
            }
            if (input.frozen) Notice(posResolvedText(language, Res.string.pos_admin_input_is_frozen_after_retention_was_en, Res.string.pos_admin_input_is_frozen_after_retention_was_ar), info = true, screen = "catalog.return_rights")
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
                    val result = gateway.review(id); currentCoroutineContext().ensureActive(); if (owns()) adopt(result)
                } }, enabled = ready())
                PosSecondaryButton(text = posResolvedText(language, Res.string.pos_admin_recover_original_signing_output_en, Res.string.pos_admin_recover_original_signing_output_ar), onClick = { runAction {
                    val result = gateway.completed(id); currentCoroutineContext().ensureActive(); if (owns()) adopt(result)
                } }, enabled = ready())
            }
        }
        review?.let { exact ->
            ReturnRightsPreview(exact.preview)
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
                if (approvalHeld) Notice(posResolvedText(language, Res.string.pos_admin_an_approval_was_attempted_recover_or_en, Res.string.pos_admin_an_approval_was_attempted_recover_or_ar), caution = true, code = "POS-CAT-019", screen = "return.rights.publication.card")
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
                ConfirmRow(posResolvedText(language, Res.string.pos_admin_i_reviewed_these_exact_documentary_v_en, Res.string.pos_admin_i_reviewed_these_exact_documentary_v_ar), exactApproved, ready() && !approvalHeld) { exactApproved = it }
                PosPrimaryButton(
                    text = posResolvedText(language, Res.string.pos_admin_authenticate_head_and_sign_exact_rev_14883b_en, Res.string.pos_admin_authenticate_head_and_sign_exact_rev_14883b_ar),
                    glyph = Glyph.SHIELD,
                    onClick = {
                        if (ready() && !approvalHeld && exactApproved && headLogin.isNotBlank() && headSecret.isNotEmpty()) {
                            val login = headLogin; val secret = headSecret.toCharArray(); headSecret = ""; exactApproved = false; approvalHeld = true
                            runAction(secret) {
                                val result = gateway.approve(exact, login, secret)
                                currentCoroutineContext().ensureActive()
                                if (owns()) adopt(result)
                            }
                        }
                    },
                    enabled = ready() && !approvalHeld && exactApproved && headLogin.isNotBlank() && headSecret.isNotEmpty(),
                )
            }
        }
        completed?.let { output ->
            ReturnRightsPreview(
                preview = output.preview,
                extraEntries = listOf(
                    PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_admin_original_root_fingerprint_en, Res.string.pos_admin_original_root_fingerprint_ar, ""), output.rootFingerprint),
                ),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PosPrimaryButton(
                    text = posText(Res.string.pos_w12_b3_activate_now_en, Res.string.pos_w12_b3_activate_now_ar),
                    glyph = Glyph.CHECK,
                    onClick = { runAction { markStaged ->
                        val result = gateway.stageActivation(output.originalActionId)
                        currentCoroutineContext().ensureActive()
                        val entryOwned = entryOwns()
                        when (result) {
                            is LocalStageResult.Staged -> {
                                val submitted = session.workflows.submit(result.operation.operationId)
                                currentCoroutineContext().ensureActive()
                                val liveDone = submitted is LocalOperationResult.Recorded &&
                                    session.workflows.acknowledgeRecorded(submitted.operationId) is LocalAcknowledgementResult.Acknowledged &&
                                    submitted.decision == LocalRecordedDecision.APPLIED
                                runtime.notifyPendingChanged()
                                if (entryOwned) {
                                    uncertainOperationId = null
                                    notice = if (liveDone) {
                                        posLocalText(Res.string.pos_w12_b3_activated_live_en, Res.string.pos_w12_b3_activated_live_ar)
                                    } else {
                                        posLocalText(Res.string.pos_w12_b3_activation_pending_notice_en, Res.string.pos_w12_b3_activation_pending_notice_ar)
                                    }
                                    markStaged()
                                }
                                if (owns()) {
                                    review = null; completed = null
                                    stagedNeedsPending = !liveDone
                                    refreshPending = true
                                }
                            }
                            is LocalStageResult.Uncertain -> {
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
                    text = posResolvedText(language, Res.string.pos_admin_stage_separate_employee_activation_n_en, Res.string.pos_admin_stage_separate_employee_activation_n_ar),
                    onClick = { runAction { markStaged ->
                        val result = gateway.stageActivation(output.originalActionId)
                        currentCoroutineContext().ensureActive()
                        val entryOwned = entryOwns()
                        when (result) {
                            is LocalStageResult.Staged -> {
                                runtime.notifyPendingChanged()
                                if (entryOwned) {
                                    uncertainOperationId = null
                                    notice = posLocalText(Res.string.pos_admin_original_activation_saved_explicitly_en, Res.string.pos_admin_original_activation_saved_explicitly_ar)
                                    markStaged()
                                }
                                if (owns()) {
                                    review = null; completed = null
                                    stagedNeedsPending = true
                                    refreshPending = true
                                }
                            }
                            is LocalStageResult.Uncertain -> {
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
                    Res.string.pos_w18_cp_return_policy_item_en,
                    Res.string.pos_w18_cp_return_policy_item_ar,
                    language.digits((page * 8 + idx + 1).toString()),
                )
                PosListCard(
                    title = itemLabel,
                    leadingGlyph = Glyph.SHIELD,
                    status = HumanizedStatus(
                        label = language.text(ref.phase.authoringLabel()),
                        info = true,
                    ),
                    infoDetailsTitle = itemLabel,
                    infoDetailsEntries = listOf(
                        PosTechnicalDetailEntry(posText(Res.string.pos_w18_cp_publication_ref_label_en, Res.string.pos_w18_cp_publication_ref_label_ar), ref.publicationId.value),
                        PosTechnicalDetailEntry(posText(Res.string.pos_w18_cp_entity_ref_label_en, Res.string.pos_w18_cp_entity_ref_label_ar), ref.entityId.value),
                        PosTechnicalDetailEntry(posText(Res.string.pos_w18_cp_action_ref_label_en, Res.string.pos_w18_cp_action_ref_label_ar), ref.originalActionId.value),
                    ),
                    enabled = ready(),
                    onClick = {
                        runAction {
                            val result = gateway.review(ref.originalActionId)
                            currentCoroutineContext().ensureActive()
                            if (owns()) adopt(result)
                        }
                    },
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (page > 0) PosSecondaryButton(text = posResolvedText(language, Res.string.pos_admin_previous_en, Res.string.pos_admin_previous_ar), onClick = { if (ready()) page-- }, enabled = ready())
                if ((page + 1) * 8 < references.size) PosSecondaryButton(text = posResolvedText(language, Res.string.pos_admin_next_en, Res.string.pos_admin_next_ar), onClick = { if (ready()) page++ }, enabled = ready())
            }
        }
    }
}

internal data class ReturnRightsRuleEditor(val category: String = "", val reason: LocalReturnRightsPublicationReason = LocalReturnRightsPublicationReason.CHANGE_OF_MIND,
    val treatment: LocalReturnRightsPublicationTreatment = LocalReturnRightsPublicationTreatment.EVIDENCE_OR_POLICY_REVIEW,
    val window: String = "", val resolution: String = "", val exception: LocalReturnRightsPublicationException? = null) {
    fun toRule(): LocalReturnRightsPublicationRule = LocalReturnRightsPublicationRule(category, reason, treatment,
        window.takeIf { it.isNotEmpty() }?.toIntStrict(), resolution.takeIf { it.isNotEmpty() }?.toIntStrict(), exception)
}
private val RETURN_RIGHTS_REVISION_REGEX = Regex("0|[1-9][0-9]*")
private val RETURN_RIGHTS_POSITIVE_INT_REGEX = Regex("[1-9][0-9]*")

internal data class ReturnRightsEditor(
    val publicationId: DomainId = DomainId.random(),
    val policy: String = "",
    val revision: String = "",
    val source: String = "",
    val accessDate: String = "",
    val english: String = "",
    val arabic: String = "",
    val rules: List<ReturnRightsRuleEditor> = listOf(ReturnRightsRuleEditor()),
    val frozen: Boolean = false,
    val jurisdictionCode: String = "EG",
) {
    fun toDraft(): LocalReturnRightsPublicationDraft {
        val normalizedRevision = normalizeAsciiDigits(revision.trim())
        require(normalizedRevision.matches(RETURN_RIGHTS_REVISION_REGEX))
        return LocalReturnRightsPublicationDraft(publicationId, DomainId(policy), Revision(normalizedRevision.toLong()), jurisdictionCode, source,
            accessDate, LocalText(english, arabic), rules.map { it.toRule() })
    }
}
private fun String.toIntStrict(): Int {
    val normalized = normalizeAsciiDigits(trim())
    require(normalized.matches(RETURN_RIGHTS_POSITIVE_INT_REGEX))
    return normalized.toInt()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReturnRightsEditorFields(input: ReturnRightsEditor, enabled: Boolean, change: (ReturnRightsEditor) -> Unit) {
    val language = LocalAppLanguage.current
    fun rule(index: Int, value: ReturnRightsRuleEditor) { change(input.copy(rules = input.rules.mapIndexed { i, r -> if (i == index) value else r })) }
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
                PosTechnicalDetailEntry(posText(Res.string.pos_w18_cp_return_policy_ref_title_en, Res.string.pos_w18_cp_return_policy_ref_title_ar), input.policy),
            ),
            extraContent = {
                PublicationField(input.policy, posText(Res.string.pos_admin_policy_id_explicit_existing_new_uuid_en, Res.string.pos_admin_policy_id_explicit_existing_new_uuid_ar), enabled) { change(input.copy(policy = it)) }
                PosSecondaryButton(
                    text = posText(Res.string.pos_w12_b3_regenerate_id_en, Res.string.pos_w12_b3_regenerate_id_ar),
                    glyph = Glyph.REFRESH,
                    onClick = { if (enabled) change(input.copy(policy = DomainId.random().value)) },
                    enabled = enabled,
                )
            },
        )
    }
    Wave17ResponsivePair(
        first = {
            PublicationField(input.revision, posText(Res.string.pos_admin_company_revision_explicit_decimal_in_en, Res.string.pos_admin_company_revision_explicit_decimal_in_ar), enabled, KeyboardType.Number) { change(input.copy(revision = it)) }
        },
        second = {
            PosDatePickerField(
                valueIso = input.accessDate.takeIf { it.isNotBlank() },
                onValueChange = { change(input.copy(accessDate = it.orEmpty())) },
                label = posText(Res.string.pos_w12_b3_source_date_label_en, Res.string.pos_w12_b3_source_date_label_ar),
                enabled = enabled,
                clearable = true,
            )
        },
    )
    PublicationField(input.source, posText(Res.string.pos_admin_documentary_https_source_not_fetched_en, Res.string.pos_admin_documentary_https_source_not_fetched_ar), enabled) { change(input.copy(source = it)) }
    Wave17ResponsivePair(
        first = {
            OutlinedTextField(
                value = input.english,
                onValueChange = { if (enabled) change(input.copy(english = it)) },
                enabled = enabled,
                singleLine = false,
                minLines = 2,
                maxLines = 6,
                label = { Text(posText(Res.string.pos_admin_continuing_rights_notice_english_en, Res.string.pos_admin_continuing_rights_notice_english_ar)) },
                shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        second = {
            OutlinedTextField(
                value = input.arabic,
                onValueChange = { if (enabled) change(input.copy(arabic = it)) },
                enabled = enabled,
                singleLine = false,
                minLines = 2,
                maxLines = 6,
                label = { Text(posText(Res.string.pos_admin_continuing_rights_notice_arabic_en, Res.string.pos_admin_continuing_rights_notice_arabic_ar)) },
                shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                modifier = Modifier.fillMaxWidth(),
            )
        },
    )
    input.rules.forEachIndexed { index, row ->
        val ruleLabel = row.category.ifBlank {
            posResolvedText(language, Res.string.pos_w12_b3_rule_unnamed_en, Res.string.pos_w12_b3_rule_unnamed_ar)
        }
        HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    posResolvedText(language, Res.string.pos_w12_b3_rule_summary_en, Res.string.pos_w12_b3_rule_summary_ar, index + 1, ruleLabel),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                if (input.rules.size > 1) {
                    PosSecondaryButton(
                        text = posResolvedText(language, Res.string.pos_admin_remove_rule_en, Res.string.pos_admin_remove_rule_ar),
                        glyph = Glyph.TRASH,
                        onClick = { if (enabled) change(input.copy(rules = input.rules.filterIndexed { i, _ -> i != index })) },
                        enabled = enabled,
                    )
                }
            }
            PublicationField(row.category, posResolvedText(language, Res.string.pos_admin_exact_category_code_en, Res.string.pos_admin_exact_category_code_ar), enabled) { rule(index, row.copy(category = it)) }
            Text(posText(Res.string.pos_w17_cp_return_reason_label_en, Res.string.pos_w17_cp_return_reason_label_ar), style = MaterialTheme.typography.labelMedium, color = Muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LocalReturnRightsPublicationReason.entries.forEach { reason ->
                    PosChip(
                        selected = row.reason == reason,
                        onClick = { if (enabled) rule(index, row.copy(reason = reason)) },
                        enabled = enabled,
                        label = language.text(reason.authoringLabel()),
                    )
                }
            }
            Text(posText(Res.string.pos_w17_cp_return_treatment_label_en, Res.string.pos_w17_cp_return_treatment_label_ar), style = MaterialTheme.typography.labelMedium, color = Muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LocalReturnRightsPublicationTreatment.entries.forEach { treatment ->
                    PosChip(
                        selected = row.treatment == treatment,
                        onClick = { if (enabled) rule(index, row.copy(treatment = treatment)) },
                        enabled = enabled,
                        label = language.text(treatment.authoringLabel()),
                    )
                }
            }
            Wave17ResponsivePair(
                first = {
                    val windowDays = normalizeAsciiDigits(row.window.trim()).toIntOrNull()
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosQuantityStepper(
                            value = windowDays ?: 0,
                            onValueChange = { next ->
                                if (enabled) rule(index, row.copy(window = if (next <= 0) "" else next.toString()))
                            },
                            label = posText(Res.string.pos_w17_cp_return_window_label_en, Res.string.pos_w17_cp_return_window_label_ar),
                            min = 0,
                            max = 365,
                            enabled = enabled,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            PosChip(
                                selected = row.window.isBlank(),
                                onClick = { if (enabled) rule(index, row.copy(window = "")) },
                                enabled = enabled,
                                label = posText(Res.string.pos_w17_cp_return_days_custom_none_en, Res.string.pos_w17_cp_return_days_custom_none_ar),
                            )
                            PosChip(
                                selected = windowDays == 14,
                                onClick = { if (enabled) rule(index, row.copy(window = "14")) },
                                enabled = enabled,
                                label = posText(Res.string.pos_w17_cp_return_days_14_en, Res.string.pos_w17_cp_return_days_14_ar),
                            )
                            PosChip(
                                selected = windowDays == 30,
                                onClick = { if (enabled) rule(index, row.copy(window = "30")) },
                                enabled = enabled,
                                label = posText(Res.string.pos_w17_cp_return_days_30_en, Res.string.pos_w17_cp_return_days_30_ar),
                            )
                        }
                    }
                },
                second = {
                    val resolutionDays = normalizeAsciiDigits(row.resolution.trim()).toIntOrNull()
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosQuantityStepper(
                            value = resolutionDays ?: 0,
                            onValueChange = { next ->
                                if (enabled) rule(index, row.copy(resolution = if (next <= 0) "" else next.toString()))
                            },
                            label = posText(Res.string.pos_w17_cp_return_resolution_label_en, Res.string.pos_w17_cp_return_resolution_label_ar),
                            min = 0,
                            max = 60,
                            enabled = enabled,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            PosChip(
                                selected = row.resolution.isBlank(),
                                onClick = { if (enabled) rule(index, row.copy(resolution = "")) },
                                enabled = enabled,
                                label = posText(Res.string.pos_w17_cp_return_days_custom_none_en, Res.string.pos_w17_cp_return_days_custom_none_ar),
                            )
                            listOf(1, 3, 7).forEach { preset ->
                                PosChip(
                                    selected = resolutionDays == preset,
                                    onClick = { if (enabled) rule(index, row.copy(resolution = preset.toString())) },
                                    enabled = enabled,
                                    label = posText(Res.string.pos_w17_cp_return_days_value_en, Res.string.pos_w17_cp_return_days_value_ar, language.digits(preset.toString())),
                                )
                            }
                        }
                    }
                },
            )
            Text(posText(Res.string.pos_w17_cp_return_exception_label_en, Res.string.pos_w17_cp_return_exception_label_ar), style = MaterialTheme.typography.labelMedium, color = Muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PosChip(
                    selected = row.exception == null,
                    onClick = { if (enabled) rule(index, row.copy(exception = null)) },
                    enabled = enabled,
                    label = posText(Res.string.pos_admin_no_exception_specified_en, Res.string.pos_admin_no_exception_specified_ar),
                )
                LocalReturnRightsPublicationException.entries.forEach { basis ->
                    PosChip(
                        selected = row.exception == basis,
                        onClick = { if (enabled) rule(index, row.copy(exception = basis)) },
                        enabled = enabled,
                        label = language.text(basis.authoringLabel()),
                    )
                }
            }
        }
    }
    PosSecondaryButton(
        text = posText(Res.string.pos_admin_add_category_reason_rule_en, Res.string.pos_admin_add_category_reason_rule_ar),
        glyph = Glyph.PLUS,
        onClick = { if (enabled && input.rules.size < 128) change(input.copy(rules = input.rules + ReturnRightsRuleEditor())) },
        enabled = enabled && input.rules.size < 128,
    )
}

@Composable
private fun PublicationField(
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
    )
}

@Composable
private fun ReturnRightsPreview(
    preview: LocalReturnRightsPublicationPreview,
    extraEntries: List<PosTechnicalDetailEntry> = emptyList(),
) {
    val language = LocalAppLanguage.current
    val definition = preview.definition
    HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                posText(Res.string.pos_admin_exact_retained_documentary_review_en, Res.string.pos_admin_exact_retained_documentary_review_ar),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            Wave18InfoDetailsButton(
                title = posText(Res.string.pos_w17_cp_tech_signing_title_en, Res.string.pos_w17_cp_tech_signing_title_ar),
                subtitle = posText(Res.string.pos_w17_cp_tech_signing_sub_en, Res.string.pos_w17_cp_tech_signing_sub_ar),
                entries = listOf(
                    PosTechnicalDetailEntry(posText(Res.string.pos_admin_company_en, Res.string.pos_admin_company_ar, ""), "${preview.companyId.value} / ${definition.policyId.value} / ${definition.companyRevision.value}"),
                    PosTechnicalDetailEntry(posText(Res.string.pos_admin_publication_en, Res.string.pos_admin_publication_ar), definition.publicationId.value),
                    PosTechnicalDetailEntry(posText(Res.string.pos_admin_documentary_https_source_not_fetched_en, Res.string.pos_admin_documentary_https_source_not_fetched_ar), "${definition.jurisdictionCode} · ${definition.legalSourceUri}", monospace = false),
                ) + extraEntries,
            )
        }
        Wave17SummaryRow(
            label = posText(Res.string.pos_w12_b3_source_date_label_en, Res.string.pos_w12_b3_source_date_label_ar),
            value = formatDisplayDate(definition.legalSourceAccessDate, language),
        )
        Wave17SummaryRow(
            label = posText(Res.string.pos_w17_cp_return_rules_count_en, Res.string.pos_w17_cp_return_rules_count_ar),
            value = language.digits(definition.rules.size.toString()),
        )
        val continuingText = language.text(definition.continuingRights)
        if (continuingText.isNotBlank()) Text(continuingText, style = MaterialTheme.typography.bodySmall)
        val notSpecifiedEn = posResolvedText(AppLanguage.ENGLISH, Res.string.pos_admin_not_specified_en, Res.string.pos_admin_not_specified_ar)
        val notSpecifiedAr = posResolvedText(AppLanguage.ARABIC, Res.string.pos_admin_not_specified_en, Res.string.pos_admin_not_specified_ar)
        definition.rules.forEach { row ->
            HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
            val receiptDaysEn = row.receiptWindowDays?.toString() ?: notSpecifiedEn
            val resolutionDaysEn = row.coveredResolutionDays?.toString() ?: notSpecifiedEn
            val receiptDaysAr = row.receiptWindowDays?.let { AppLanguage.ARABIC.digits(it.toString()) } ?: notSpecifiedAr
            val resolutionDaysAr = row.coveredResolutionDays?.let { AppLanguage.ARABIC.digits(it.toString()) } ?: notSpecifiedAr
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${BilingualRtlFormatting.isolateCode(row.categoryCode)} · ${language.text(row.reason.authoringLabel())}", style = MaterialTheme.typography.titleSmall)
                Text(language.text(row.treatment.authoringLabel()), style = MaterialTheme.typography.bodySmall, color = Muted)
                Text(
                    posResolvedText(
                        language,
                        Res.string.pos_admin_receipt_days_resolution_days_en,
                        Res.string.pos_admin_receipt_days_resolution_days_ar,
                        receiptDaysEn,
                        resolutionDaysEn,
                        receiptDaysAr,
                        resolutionDaysAr,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(posResolvedText(language, Res.string.pos_admin_exception_en, Res.string.pos_admin_exception_ar) + (row.exceptionBasis?.let { language.text(it.authoringLabel()) }
                    ?: posResolvedText(language, Res.string.pos_admin_not_specified_en, Res.string.pos_admin_not_specified_ar)), style = MaterialTheme.typography.bodySmall, color = Muted)
            }
        }
    }
}

private fun LocalReturnRightsPublicationReason.authoringLabel(): LocalText = when (this) {
    LocalReturnRightsPublicationReason.CHANGE_OF_MIND -> posLocalText(Res.string.pos_admin_change_of_mind_en, Res.string.pos_admin_change_of_mind_ar)
    LocalReturnRightsPublicationReason.WRONG_SUPPLIED_ITEM -> posLocalText(Res.string.pos_admin_wrong_supplied_item_en, Res.string.pos_admin_wrong_supplied_item_ar)
    LocalReturnRightsPublicationReason.DEFECTIVE_OR_DAMAGED -> posLocalText(Res.string.pos_admin_defective_or_damaged_en, Res.string.pos_admin_defective_or_damaged_ar)
    LocalReturnRightsPublicationReason.MERCHANT_PREPARATION_ERROR -> posLocalText(Res.string.pos_admin_merchant_preparation_error_en, Res.string.pos_admin_merchant_preparation_error_ar)
    LocalReturnRightsPublicationReason.QUALITY_COMPLAINT -> posLocalText(Res.string.pos_admin_quality_complaint_en, Res.string.pos_admin_quality_complaint_ar)
    LocalReturnRightsPublicationReason.FAILED_DELIVERY -> posLocalText(Res.string.pos_admin_failed_delivery_en, Res.string.pos_admin_failed_delivery_ar)
    LocalReturnRightsPublicationReason.UNPERFORMED_SERVICE -> posLocalText(Res.string.pos_admin_unperformed_service_en, Res.string.pos_admin_unperformed_service_ar)
}
private fun LocalReturnRightsPublicationTreatment.authoringLabel(): LocalText = when (this) {
    LocalReturnRightsPublicationTreatment.RECEIPT_WINDOW -> posLocalText(Res.string.pos_admin_receipt_window_en, Res.string.pos_admin_receipt_window_ar)
    LocalReturnRightsPublicationTreatment.CATEGORY_EXCEPTION_REVIEW -> posLocalText(Res.string.pos_admin_category_exception_review_en, Res.string.pos_admin_category_exception_review_ar)
    LocalReturnRightsPublicationTreatment.EVIDENCE_OR_POLICY_REVIEW -> posLocalText(Res.string.pos_admin_evidence_or_policy_review_en, Res.string.pos_admin_evidence_or_policy_review_ar)
}
private fun LocalReturnRightsPublicationException.authoringLabel(): LocalText = when (this) {
    LocalReturnRightsPublicationException.PERISHABLE_OR_PREPARED_FOOD -> posLocalText(Res.string.pos_admin_perishable_or_prepared_food_en, Res.string.pos_admin_perishable_or_prepared_food_ar)
    LocalReturnRightsPublicationException.CORRECTLY_SUPPLIED_CUSTOMER_SPECIFIED_GOODS -> posLocalText(Res.string.pos_admin_correctly_supplied_customer_specifie_en, Res.string.pos_admin_correctly_supplied_customer_specifie_ar)
    LocalReturnRightsPublicationException.VERIFIED_OPENED_HYGIENE_SENSITIVE_PACKAGING -> posLocalText(Res.string.pos_admin_verified_opened_hygiene_sensitive_pa_en, Res.string.pos_admin_verified_opened_hygiene_sensitive_pa_ar)
}
