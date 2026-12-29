package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.types.DomainId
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
    val hasDraft: Boolean get() = editor.value != null
    fun retireAttachment() { lifetime.retire() }
    fun clear(denied: Boolean = false) {
        try { lifetime.retire(denied) }
        finally { editor.value = null; retainedActionId.value = null; approvalHeld.value = false; notice.value = null }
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
    var generation by remember(session, token.entryId, attachment, identity) { mutableStateOf(0L) }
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
    var page by remember(session, token.entryId, attachment, identity) { mutableStateOf(0) }
    var refreshPending by remember(session, token.entryId, attachment, identity) { mutableStateOf(false) }
    var editor by drafts.editor
    var original by drafts.retainedActionId
    var approvalHeld by drafts.approvalHeld
    var notice by drafts.notice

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
    if (statusPhase == PublicationStatusState.Idle || statusPhase == PublicationStatusState.Loading) {
        PosLoadingState()
    }


    Surface(shape = MaterialTheme.shapes.medium, tonalElevation = 1.dp) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(posText(Res.string.pos_admin_company_return_rights_documentary_po_en, Res.string.pos_admin_company_return_rights_documentary_po_ar), style = MaterialTheme.typography.titleMedium)
            Notice(posText(Res.string.pos_admin_documentary_rules_only_no_customer_r_en, Res.string.pos_admin_documentary_rules_only_no_customer_r_ar), info = true, screen = "catalog.return_rights")
            if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
            problem?.let { Notice(localProblem(it), caution = true, screen = "catalog.return_rights", code = "POS-CAT-020") }
            notice?.let { Notice(language.text(it), info = true, screen = "catalog.return_rights") }
            OutlinedButton(onClick = ::readStatus, enabled = ready(), modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_admin_refresh_current_access_retained_publ_en, Res.string.pos_admin_refresh_current_access_retained_publ_ar))
            }
            if (editor == null && review == null && completed == null) {
                Button(onClick = {
                    if (ready() && latestMayStart && status?.mayPrepare == true) {
                        editor = ReturnRightsEditor(); original = null; approvalHeld = false; notice = null; syncGuard()
                    }
                }, enabled = ready() && mayStartNew && status?.mayPrepare == true, modifier = Modifier.touchTarget()) {
                    Text(posText(Res.string.pos_admin_propose_documentary_policy_not_sign_en, Res.string.pos_admin_propose_documentary_policy_not_sign_ar))
                }
            }
            editor?.let { input ->
                ReturnRightsEditorFields(input, ready() && !input.frozen) { changed ->
                    if (ready() && editor?.frozen == false) { editor = changed; syncGuard() }
                }
                Text(posResolvedText(language, Res.string.pos_admin_original_publication_id_en, Res.string.pos_admin_original_publication_id_ar, input.publicationId.value))
                Button(onClick = {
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
                }, enabled = ready() && mayStartNew && status?.mayPrepare == true, modifier = Modifier.touchTarget()) {
                    Text((if (input.frozen) posResolvedText(language, Res.string.pos_admin_retry_the_same_exact_proposal_recove_7413e2_en, Res.string.pos_admin_retry_the_same_exact_proposal_recove_7413e2_ar) else posResolvedText(language, Res.string.pos_admin_retain_exact_proposal_and_review_en, Res.string.pos_admin_retain_exact_proposal_and_review_ar)))
                }
                if (input.frozen) Notice(posResolvedText(language, Res.string.pos_admin_input_is_frozen_after_retention_was_en, Res.string.pos_admin_input_is_frozen_after_retention_was_ar), info = true, screen = "catalog.return_rights")
                OutlinedButton(onClick = { if (ready()) { editor = null; syncGuard() } }, enabled = ready(), modifier = Modifier.touchTarget()) {
                    Text(posResolvedText(language, Res.string.pos_admin_dismiss_input_preserve_any_native_re_en, Res.string.pos_admin_dismiss_input_preserve_any_native_re_ar))
                }
            }
            original?.let { id ->
                Text(posResolvedText(language, Res.string.pos_admin_original_native_action_en, Res.string.pos_admin_original_native_action_ar, id.value))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { runAction {
                        val result = gateway.review(id); currentCoroutineContext().ensureActive(); if (owns()) adopt(result)
                    } }, enabled = ready(), modifier = Modifier.touchTarget()) { Text(posResolvedText(language, Res.string.pos_admin_re_read_original_review_en, Res.string.pos_admin_re_read_original_review_ar)) }
                    OutlinedButton(onClick = { runAction {
                        val result = gateway.completed(id); currentCoroutineContext().ensureActive(); if (owns()) adopt(result)
                    } }, enabled = ready(), modifier = Modifier.touchTarget()) { Text(posResolvedText(language, Res.string.pos_admin_recover_original_signing_output_en, Res.string.pos_admin_recover_original_signing_output_ar)) }
                }
            }
            review?.let { exact ->
                ReturnRightsPreview(exact.preview)
                Text(posResolvedText(language, Res.string.pos_admin_company_head_en, Res.string.pos_admin_company_head_ar, exact.displayAction.companyName, exact.displayAction.headName))
                Text(posResolvedText(language, Res.string.pos_admin_original_root_fingerprint_en, Res.string.pos_admin_original_root_fingerprint_ar, exact.displayAction.rootFingerprint))
                Text(posResolvedText(language, Res.string.pos_admin_exact_content_digest_en, Res.string.pos_admin_exact_content_digest_ar, exact.displayAction.proposal.contentDigest.value))
                if (approvalHeld) Notice(posResolvedText(language, Res.string.pos_admin_an_approval_was_attempted_recover_or_en, Res.string.pos_admin_an_approval_was_attempted_recover_or_ar), caution = true, code = "POS-CAT-019", screen = "return.rights.publication.card")
                OutlinedTextField(headLogin, { if (ready() && !approvalHeld) headLogin = it }, enabled = ready() && !approvalHeld,
                    singleLine = true, label = { Text(posText(Res.string.pos_admin_original_company_head_login_en, Res.string.pos_admin_original_company_head_login_ar)) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(headSecret, { if (ready() && !approvalHeld) headSecret = it }, enabled = ready() && !approvalHeld,
                    singleLine = true, visualTransformation = PasswordVisualTransformation(), label = { Text(posText(Res.string.pos_admin_head_password_transient_en, Res.string.pos_admin_head_password_transient_ar)) }, modifier = Modifier.fillMaxWidth())
                ConfirmRow(posResolvedText(language, Res.string.pos_admin_i_reviewed_these_exact_documentary_v_en, Res.string.pos_admin_i_reviewed_these_exact_documentary_v_ar), exactApproved, ready() && !approvalHeld) { exactApproved = it }
                Button(onClick = {
                    if (ready() && !approvalHeld && exactApproved && headLogin.isNotBlank() && headSecret.isNotEmpty()) {
                        val login = headLogin; val secret = headSecret.toCharArray(); headSecret = ""; exactApproved = false; approvalHeld = true
                        runAction(secret) {
                            val result = gateway.approve(exact, login, secret)
                            currentCoroutineContext().ensureActive()
                            if (owns()) adopt(result)
                        }
                    }
                }, enabled = ready() && !approvalHeld && exactApproved && headLogin.isNotBlank() && headSecret.isNotEmpty(), modifier = Modifier.touchTarget()) {
                    Text(posResolvedText(language, Res.string.pos_admin_authenticate_head_and_sign_exact_rev_14883b_en, Res.string.pos_admin_authenticate_head_and_sign_exact_rev_14883b_ar))
                }
            }
            completed?.let { output ->
                ReturnRightsPreview(output.preview)
                Text(posResolvedText(language, Res.string.pos_admin_original_root_fingerprint_en, Res.string.pos_admin_original_root_fingerprint_ar, output.rootFingerprint))
                Button(onClick = { runAction { markStaged ->
                    val result = gateway.stageActivation(output.originalActionId)
                    currentCoroutineContext().ensureActive()
                    val entryOwned = entryOwns()
                    when (result) {
                        is LocalStageResult.Staged -> {
                            if (entryOwned) {
                                notice = posLocalText(Res.string.pos_admin_original_activation_saved_explicitly_en, Res.string.pos_admin_original_activation_saved_explicitly_ar)
                                markStaged()
                            }
                            if (owns()) {
                                review = null; completed = null
                                refreshPending = true
                            }
                        }
                        is LocalStageResult.Uncertain -> {
                            if (entryOwned) {
                                notice = posLocalText(Res.string.pos_admin_staging_is_uncertain_recover_the_ori_cfad35_en, Res.string.pos_admin_staging_is_uncertain_recover_the_ori_cfad35_ar, result.operationId.value)
                                markStaged()
                            }
                            if (owns()) {
                                review = null; completed = null
                                refreshPending = true
                            }
                        }
                        is LocalStageResult.NotStaged -> if (owns()) unavailable(result.problem)
                    }
                } }, enabled = ready(), modifier = Modifier.touchTarget()) {
                    Text(posResolvedText(language, Res.string.pos_admin_stage_separate_employee_activation_n_en, Res.string.pos_admin_stage_separate_employee_activation_n_ar))
                }
            }
            if (editor == null && review == null && completed == null) status?.references?.let { references ->
                references.drop(page * 8).take(8).forEach { ref ->
                    OutlinedButton(onClick = { runAction {
                        val result = gateway.review(ref.originalActionId); currentCoroutineContext().ensureActive(); if (owns()) adopt(result)
                    } }, enabled = ready(), modifier = Modifier.touchTarget()) {
                        Text("${ref.publicationId.value} · ${language.text(ref.phase.authoringLabel())}")
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (page > 0) OutlinedButton(onClick = { if (ready()) page-- }, enabled = ready(), modifier = Modifier.touchTarget()) { Text(posResolvedText(language, Res.string.pos_admin_previous_en, Res.string.pos_admin_previous_ar)) }
                    if ((page + 1) * 8 < references.size) OutlinedButton(onClick = { if (ready()) page++ }, enabled = ready(), modifier = Modifier.touchTarget()) { Text(posResolvedText(language, Res.string.pos_admin_next_en, Res.string.pos_admin_next_ar)) }
                }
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
internal data class ReturnRightsEditor(val publicationId: DomainId = DomainId.random(), val policy: String = "", val revision: String = "",
    val source: String = "", val accessDate: String = "", val english: String = "", val arabic: String = "",
    val rules: List<ReturnRightsRuleEditor> = listOf(ReturnRightsRuleEditor()), val frozen: Boolean = false) {
    fun toDraft(): LocalReturnRightsPublicationDraft {
        require(revision.matches(Regex("0|[1-9][0-9]*")))
        return LocalReturnRightsPublicationDraft(publicationId, DomainId(policy), Revision(revision.toLong()), "EG", source,
            accessDate, LocalText(english, arabic), rules.map { it.toRule() })
    }
}
private fun String.toIntStrict(): Int { require(matches(Regex("[1-9][0-9]*"))); return toInt() }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReturnRightsEditorFields(input: ReturnRightsEditor, enabled: Boolean, change: (ReturnRightsEditor) -> Unit) {
    val language = LocalAppLanguage.current
    fun rule(index: Int, value: ReturnRightsRuleEditor) { change(input.copy(rules = input.rules.mapIndexed { i, r -> if (i == index) value else r })) }
    PublicationField(input.policy, posText(Res.string.pos_admin_policy_id_explicit_existing_new_uuid_en, Res.string.pos_admin_policy_id_explicit_existing_new_uuid_ar), enabled) { change(input.copy(policy = it)) }
    PublicationField(input.revision, posText(Res.string.pos_admin_company_revision_explicit_decimal_in_en, Res.string.pos_admin_company_revision_explicit_decimal_in_ar), enabled) { change(input.copy(revision = it)) }
    PublicationField(input.source, posText(Res.string.pos_admin_documentary_https_source_not_fetched_en, Res.string.pos_admin_documentary_https_source_not_fetched_ar), enabled) { change(input.copy(source = it)) }
    PublicationField(input.accessDate, posText(Res.string.pos_admin_source_access_date_yyyy_mm_dd_not_cu_en, Res.string.pos_admin_source_access_date_yyyy_mm_dd_not_cu_ar), enabled) { change(input.copy(accessDate = it)) }
    PublicationField(input.english, posText(Res.string.pos_admin_continuing_rights_notice_english_en, Res.string.pos_admin_continuing_rights_notice_english_ar), enabled) { change(input.copy(english = it)) }
    PublicationField(input.arabic, posText(Res.string.pos_admin_continuing_rights_notice_arabic_en, Res.string.pos_admin_continuing_rights_notice_arabic_ar), enabled) { change(input.copy(arabic = it)) }
    input.rules.forEachIndexed { index, row ->
        Text(posResolvedText(language, Res.string.pos_admin_rule_en, Res.string.pos_admin_rule_ar, index + 1), style = MaterialTheme.typography.titleSmall)
        PublicationField(row.category, posResolvedText(language, Res.string.pos_admin_exact_category_code_en, Res.string.pos_admin_exact_category_code_ar), enabled) { rule(index, row.copy(category = it)) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LocalReturnRightsPublicationReason.entries.forEach { reason ->
                FilterChip(row.reason == reason, onClick = { if (enabled) rule(index, row.copy(reason = reason)) }, enabled = enabled,
                    label = { Text(language.text(reason.authoringLabel())) }, modifier = Modifier.touchTarget())
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LocalReturnRightsPublicationTreatment.entries.forEach { treatment ->
                FilterChip(row.treatment == treatment, onClick = { if (enabled) rule(index, row.copy(treatment = treatment)) }, enabled = enabled,
                    label = { Text(language.text(treatment.authoringLabel())) }, modifier = Modifier.touchTarget())
            }
        }
        PublicationField(row.window, posResolvedText(language, Res.string.pos_admin_receipt_window_days_blank_not_specif_en, Res.string.pos_admin_receipt_window_days_blank_not_specif_ar), enabled) { rule(index, row.copy(window = it)) }
        PublicationField(row.resolution, posResolvedText(language, Res.string.pos_admin_covered_resolution_days_blank_not_sp_en, Res.string.pos_admin_covered_resolution_days_blank_not_sp_ar), enabled) { rule(index, row.copy(resolution = it)) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(row.exception == null, onClick = { if (enabled) rule(index, row.copy(exception = null)) }, enabled = enabled,
                label = { Text(posText(Res.string.pos_admin_no_exception_specified_en, Res.string.pos_admin_no_exception_specified_ar)) }, modifier = Modifier.touchTarget())
            LocalReturnRightsPublicationException.entries.forEach { basis ->
                FilterChip(row.exception == basis, onClick = { if (enabled) rule(index, row.copy(exception = basis)) }, enabled = enabled,
                    label = { Text(language.text(basis.authoringLabel())) }, modifier = Modifier.touchTarget())
            }
        }
        if (input.rules.size > 1) OutlinedButton(onClick = { if (enabled) change(input.copy(rules = input.rules.filterIndexed { i, _ -> i != index })) },
            enabled = enabled, modifier = Modifier.touchTarget()) { Text(posResolvedText(language, Res.string.pos_admin_remove_rule_en, Res.string.pos_admin_remove_rule_ar)) }
    }
    OutlinedButton(onClick = { if (enabled && input.rules.size < 128) change(input.copy(rules = input.rules + ReturnRightsRuleEditor())) },
        enabled = enabled && input.rules.size < 128, modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_admin_add_category_reason_rule_en, Res.string.pos_admin_add_category_reason_rule_ar)) }
}

@Composable
private fun PublicationField(value: String, title: String, enabled: Boolean, change: (String) -> Unit) {
    OutlinedTextField(value, onValueChange = { if (enabled) change(it) }, enabled = enabled,
        singleLine = true, label = { Text(title) }, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun ReturnRightsPreview(preview: LocalReturnRightsPublicationPreview) {
    val language = LocalAppLanguage.current
    val definition = preview.definition
    Text(posText(Res.string.pos_admin_exact_retained_documentary_review_en, Res.string.pos_admin_exact_retained_documentary_review_ar), style = MaterialTheme.typography.titleSmall)
    Text("${preview.companyId.value} / ${definition.policyId.value} / ${definition.companyRevision.value}")
    Text(definition.publicationId.value)
    Text("${definition.jurisdictionCode} / ${definition.legalSourceUri} / ${definition.legalSourceAccessDate}")
    Text(definition.continuingRights.english)
    Text(definition.continuingRights.arabic)
    definition.rules.forEach { row ->
        Text("${row.categoryCode} / ${language.text(row.reason.authoringLabel())} / ${language.text(row.treatment.authoringLabel())}")
        Text(posResolvedText(language, Res.string.pos_admin_receipt_days_resolution_days_en, Res.string.pos_admin_receipt_days_resolution_days_ar, row.receiptWindowDays ?: "Not specified", row.coveredResolutionDays ?: "Not specified", row.receiptWindowDays ?: "غير محدد", row.coveredResolutionDays ?: "غير محدد"))
        Text(posResolvedText(language, Res.string.pos_admin_exception_en, Res.string.pos_admin_exception_ar) + (row.exceptionBasis?.let { language.text(it.authoringLabel()) }
            ?: posResolvedText(language, Res.string.pos_admin_not_specified_en, Res.string.pos_admin_not_specified_ar)))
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
private fun com.ukkera.pos.security.CompanyBusinessPublicationPhase.authoringLabel(): LocalText = when (this) {
    com.ukkera.pos.security.CompanyBusinessPublicationPhase.PREPARED -> posLocalText(Res.string.pos_admin_prepared_en, Res.string.pos_admin_prepared_ar)
    com.ukkera.pos.security.CompanyBusinessPublicationPhase.SIGNING_INTENT -> posLocalText(Res.string.pos_admin_signing_outcome_uncertain_en, Res.string.pos_admin_signing_outcome_uncertain_ar)
    com.ukkera.pos.security.CompanyBusinessPublicationPhase.COMPLETED -> posLocalText(Res.string.pos_admin_signing_completed_en, Res.string.pos_admin_signing_completed_ar)
}
