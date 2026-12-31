package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.*
import kotlin.time.Instant
import com.ukkera.pos.app.resources.*

internal class LocalSerialRegistrationEntryDrafts {
    val lifetime = LocalConfigurationEntryLifetime()
    val editor = mutableStateOf(SerialRegistrationEditor())
    val original = mutableStateOf<DomainId?>(null)
    val approvalHeld = mutableStateOf(false)
    val hasDraft get() = editor.value.dirty || original.value != null
    fun retireAttachment() { lifetime.retire() }
    fun clear(denied: Boolean = false) {
        try { lifetime.retire(denied) }
        finally { editor.value = SerialRegistrationEditor(); original.value = null; approvalHeld.value = false }
    }
}

internal data class SerialRegistrationEditor(
    val registrationId: String = "", val skuId: String = "", val serialCode: String = "",
    val serialId: DomainId = DomainId.random(), val publicationId: DomainId = DomainId.random(),
    val from: String = "", val until: String = "", val source: LocalSerialRegistrationAuthoringSource? = null,
    val frozen: LocalSerialRegistrationDraft? = null,
) {
    val dirty get() = registrationId.isNotEmpty() || skuId.isNotEmpty() || serialCode.isNotEmpty() || from.isNotEmpty() || until.isNotEmpty() || frozen != null
    fun draft(): LocalSerialRegistrationDraft = frozen ?: requireNotNull(source).let { source ->
        require(source.registrationId == DomainId(registrationId) && source.skuId == DomainId(skuId))
        LocalSerialRegistrationDraft(publicationId, source.registrationId, requireNotNull(source.nextRevision), source.previous,
            source.previousDefinition?.serialId ?: serialId, serialCode, source.skuId, source.skuPublicationId,
            source.skuPublicationDigest, UtcInstant(Instant.fromEpochMilliseconds(requireNotNull(from.toLongOrNull()))),
            until.takeIf { it.isNotEmpty() }?.let { UtcInstant(Instant.fromEpochMilliseconds(requireNotNull(it.toLongOrNull()))) })
    }
}

@Composable
private fun SerialPublicationPreview(preview: LocalSerialPublicationPreview) {
    val language = LocalAppLanguage.current
    when (preview) {
        is LocalSerialPublicationPreview.Authority -> {
            val value = preview.definition
            Text(posResolvedText(language, Res.string.pos_admin_permanent_sole_exact_code_authority_en, Res.string.pos_admin_permanent_sole_exact_code_authority_ar))
            Text(posResolvedText(language, Res.string.pos_admin_company_branch_en, Res.string.pos_admin_company_branch_ar, value.company.companyId.value, value.origin.originalScope.branchId.value))
            Text(posResolvedText(language, Res.string.pos_admin_authority_publication_en, Res.string.pos_admin_authority_publication_ar, value.authorityId.value, value.publicationId.value))
            Text(posResolvedText(language, Res.string.pos_admin_original_issuer_head_en, Res.string.pos_admin_original_issuer_head_ar, value.origin.originalIssuerId.value, value.origin.headAuthorityId.value))
            Text(posResolvedText(language, Res.string.pos_admin_original_allocation_en, Res.string.pos_admin_original_allocation_ar, value.origin.originalAllocationId.value, value.origin.originalAllocationDigest.value))
            Text(posResolvedText(language, Res.string.pos_admin_root_fingerprint_d09051_en, Res.string.pos_admin_root_fingerprint_d09051_ar, value.origin.rootFingerprint))
            Text(posResolvedText(language, Res.string.pos_admin_founding_root_root_key_en, Res.string.pos_admin_founding_root_root_key_ar, value.origin.foundingActionId.value, value.origin.rootId.value, value.origin.rootKeyId.value))
            Text(posResolvedText(language, Res.string.pos_admin_root_document_digest_en, Res.string.pos_admin_root_document_digest_ar, value.origin.rootDocumentDigest.value))
            Text(posResolvedText(language, Res.string.pos_admin_head_enrollment_issuer_key_en, Res.string.pos_admin_head_enrollment_issuer_key_ar, value.origin.headEnrollmentId.value, value.origin.originalIssuerKeyId.value))
            Text(posResolvedText(language, Res.string.pos_admin_issuer_delegation_digest_en, Res.string.pos_admin_issuer_delegation_digest_ar, value.origin.originalIssuerDelegationDigest.value))
            Text(posResolvedText(language, Res.string.pos_admin_permanent_purpose_en, Res.string.pos_admin_permanent_purpose_ar, value.purpose))
        }
        is LocalSerialPublicationPreview.Registration -> {
            val value = preview.definition
            Text(posResolvedText(language, Res.string.pos_admin_company_branch_en, Res.string.pos_admin_company_branch_ar, value.company.companyId.value, value.scope.branchId.value))
            Text(posResolvedText(language, Res.string.pos_admin_registration_publication_revision_en, Res.string.pos_admin_registration_publication_revision_ar, value.registrationId.value, value.publicationId.value, value.revision.value))
            Text(posResolvedText(language, Res.string.pos_admin_exact_serial_code_en, Res.string.pos_admin_exact_serial_code_ar, value.serialId.value, value.serialCode))
            Text(posResolvedText(language, Res.string.pos_admin_sku_publication_digest_en, Res.string.pos_admin_sku_publication_digest_ar, value.skuId.value, value.skuPublicationId.value, value.skuPublicationDigest.value))
            Text(posResolvedText(language, Res.string.pos_admin_authority_publication_en, Res.string.pos_admin_authority_publication_ar, value.serialAuthority.authorityId.value, value.serialAuthority.publicationId.value))
            Text(posResolvedText(language, Res.string.pos_admin_authority_content_origin_digests_en, Res.string.pos_admin_authority_content_origin_digests_ar, value.serialAuthority.contentDigest.value, value.serialAuthority.issuerOriginDigest.value))
            Text(posResolvedText(language, Res.string.pos_admin_allocation_digest_en, Res.string.pos_admin_allocation_digest_ar, value.allocationId.value, value.allocationDigest.value))
            Text(posResolvedText(language, Res.string.pos_admin_valid_from_utc_milliseconds_exclusiv_en, Res.string.pos_admin_valid_from_utc_milliseconds_exclusiv_ar, value.validFrom.value.toEpochMilliseconds(), value.validUntil?.value?.toEpochMilliseconds() ?: "none", value.validUntil?.value?.toEpochMilliseconds() ?: "بلا نهاية"))
            Text(posResolvedText(language, Res.string.pos_admin_exact_predecessor_3b90d9_en, Res.string.pos_admin_exact_predecessor_3b90d9_ar, value.previous?.let { "${it.publicationId.value} / ${it.revision.value} / ${it.contentDigest.value}" } ?: "genesis", value.previous?.let { "${it.publicationId.value} / ${it.revision.value} / ${it.contentDigest.value}" } ?: "بداية"))
        }
    }
}

/**
 * Verifies the canonical SHA-256 digest and decoded publication payload off the UI/composition thread.
 */
internal suspend fun verifySerialPublicationReviewPayload(
    action: LocalCompanyPublicationReviewData,
    preview: LocalSerialPublicationPreview,
): Boolean = withContext(Dispatchers.Default) {
    runCatching {
        val proposal = action.proposal
        val bytes = proposal.copyCanonicalContent()
        try {
            require(sha256(bytes) == proposal.contentDigest)
            val decoded = when (proposal.kind) {
                CompanyBusinessPublicationKind.SERIAL_AUTHORITY_V1 ->
                    LocalSerialAuthorityPublicationCodecV1.decodeCanonicalPublication(bytes).let {
                        require(it.company == proposal.company && it.publicationId == proposal.publicationId &&
                            it.authorityId == proposal.entityId)
                        LocalSerialPublicationPreview.Authority(it)
                    }
                CompanyBusinessPublicationKind.SERIAL_REGISTRATION_V1 ->
                    LocalSerialRegistrationPublicationCodecV1.decodeCanonicalPublication(bytes).let {
                        require(it.company == proposal.company && it.publicationId == proposal.publicationId &&
                            it.registrationId == proposal.entityId)
                        LocalSerialPublicationPreview.Registration(it)
                    }
                else -> null
            }
            decoded != null && decoded == preview
        } finally {
            bytes.fill(0)
        }
    }.getOrDefault(false)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalSerialRegistrationPublicationCard(runtime: UkkeraRuntime, token: NavigationToken,
    drafts: LocalSerialRegistrationEntryDrafts, parentReady: Boolean, mayStartNew: Boolean,
    employeeAccessDenied: () -> Unit, guardChanged: (Boolean, Boolean) -> Unit,
    activationStaged: (NavigationToken) -> Unit,
    workHost: PublicationCardWorkHost? = null) {
    val session = runtime.localSessionFor(token) ?: return
    val attachment = runtime.presentation.collectAsState().value.localAttachment
    val identity = drafts.lifetime.identity
    val gateway = remember(session, attachment) { session.companyCatalog.serialRegistrations }
    val language = LocalAppLanguage.current
    if (!gateway.configured) {
        PosCard {
            Notice(
                posText(
                    Res.string.pos_w12_b3_serial_unavailable_en,
                    Res.string.pos_w12_b3_serial_unavailable_ar,
                ),
                info = true,
            )
        }
        return
    }
    val fallbackScope = rememberCoroutineScope()
    val effectiveWorkHost = workHost ?: remember(fallbackScope) { PublicationCardWorkHost(fallbackScope) }
    val cardWorkKey = "serial-registration"
    val hostWorking by effectiveWorkHost.isWorking(cardWorkKey).collectAsState()
    val latestToken by rememberUpdatedState(token)
    val latestParent by rememberUpdatedState(parentReady)
    val latestStart by rememberUpdatedState(mayStartNew)
    val latestDenied by rememberUpdatedState(employeeAccessDenied)
    val latestGuard by rememberUpdatedState(guardChanged)
    val latestStaged by rememberUpdatedState(activationStaged)
    var alive by remember(identity) { mutableStateOf(true) }
    var work by remember(identity) { mutableStateOf<Job?>(null) }
    var localWorking by remember(identity) { mutableStateOf(false) }
    val working = localWorking || hostWorking
    var status by remember(identity) { mutableStateOf<LocalSerialPublicationStatus?>(null) }
    var review by remember(identity) { mutableStateOf<LocalSerialPublicationReview?>(null) }
    var completed by remember(identity) { mutableStateOf<LocalSerialPublicationCompleted?>(null) }
    var login by remember(identity) { mutableStateOf("") }
    var secret by remember(identity) { mutableStateOf("") }
    var confirmed by remember(identity) { mutableStateOf(false) }
    var refreshPending by remember(identity) { mutableStateOf(false) }
    var problem by remember(identity) { mutableStateOf<LocalServiceProblem?>(null) }
    var notice by remember(identity) { mutableStateOf<LocalText?>(null) }
    var stagedNeedsPending by remember(identity) { mutableStateOf(false) }
    var generatedRegistrationId by remember(identity) { mutableStateOf(DomainId.random()) }
    var skuPickerVisible by remember(identity) { mutableStateOf(false) }
    var skuOptions by remember(identity) { mutableStateOf<List<PosPickerOption<LocalRecord>>>(emptyList()) }
    var skuOptionsLoading by remember(identity) { mutableStateOf(false) }
    var skuLoadingMore by remember(identity) { mutableStateOf(false) }
    var skuNextCursor by remember(identity) { mutableStateOf<String?>(null) }
    var skuSearchQuery by remember(identity) { mutableStateOf("") }
    var selectedSkuLabel by remember(identity) { mutableStateOf<String?>(null) }
    var page by remember(identity) { mutableIntStateOf(0) }
    var editor by drafts.editor
    var original by drafts.original
    var held by drafts.approvalHeld
    val effectiveRegistrationId = editor.registrationId.ifBlank { generatedRegistrationId.value }

    fun toSerialPickerOptions(records: List<LocalRecord>): List<PosPickerOption<LocalRecord>> {
        val allSkus = records.filter { it.reference.kind == LocalRecordKind.SKU }
        val serialMarked = allSkus.filter { rec ->
            rec.values.any { v ->
                val lbl = v.label.english.lowercase()
                val valEn = v.value.english.lowercase()
                (lbl.contains("track") && valEn.contains("serial")) || valEn == "serial"
            }
        }
        val effective = if (serialMarked.isNotEmpty()) serialMarked else allSkus
        return effective.map { rec ->
            PosPickerOption(
                id = rec.reference.id.value,
                value = rec,
                title = language.text(rec.title),
                subtitle = rec.values.firstOrNull()?.let { "${language.text(it.label)}: ${language.text(it.value)}" },
                badge = rec.status?.let { language.text(it) },
            )
        }
    }

    LaunchedEffect(skuPickerVisible, skuSearchQuery, session, attachment) {
        if (!skuPickerVisible) return@LaunchedEffect
        if (skuSearchQuery.isNotBlank()) kotlinx.coroutines.delay(250)
        skuOptionsLoading = true
        val loaded = runCatching {
            session.workflows.read(
                LocalWorkflowQuery(
                    LocalWorkflow.CATALOG,
                    search = skuSearchQuery.trim(),
                ),
            )
        }.onFailure { if (it is CancellationException) throw it }.getOrNull()
        val availablePage = (loaded as? LocalReadResult.Available)?.page
        skuOptions = toSerialPickerOptions(availablePage?.records.orEmpty())
        skuNextCursor = availablePage?.nextCursor
        skuOptionsLoading = false
    }

    // Our own leave-guard updates change navigation revision without replacing this entry.
    fun entryOwns() = drafts.lifetime.isCurrent(identity) && runtime.ownsLocalAttachment(session, latestToken, attachment)
    fun owns() = alive && entryOwns()
    fun ready() = owns() && runtime.navigator.isCurrent(latestToken) && latestParent && !working
    fun failure(value: LocalServiceProblem, native: SelfOwnedInstallationFailureV1? = null) {
        secret = ""; confirmed = false
        if (value == LocalServiceProblem.DENIED && native != SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED) { latestDenied(); return }
        if (value == LocalServiceProblem.SESSION_ENDED) runtime.localSessionEnded(session)
        problem = value
    }
    suspend fun adopt(result: LocalSerialPublicationResult, expected: DomainId? = null) {
        val id = when (result) {
            is LocalSerialPublicationResult.Review -> result.review.displayAction.originalActionId
            is LocalSerialPublicationResult.Completed -> result.publication.originalActionId
            is LocalSerialPublicationResult.Unavailable -> null
        }
        if (expected != null && id != null && expected != id) { failure(LocalServiceProblem.UNAVAILABLE); return }
        val preview = when (result) {
            is LocalSerialPublicationResult.Review -> result.review.preview
            is LocalSerialPublicationResult.Completed -> result.publication.preview
            is LocalSerialPublicationResult.Unavailable -> null
        }
        val company = when (preview) {
            is LocalSerialPublicationPreview.Authority -> preview.definition.company.companyId
            is LocalSerialPublicationPreview.Registration -> preview.definition.company.companyId
            null -> null
        }
        if (company != null && company != session.display.companyId ||
            preview is LocalSerialPublicationPreview.Registration && preview.definition.scope.branchId != session.display.branchId) {
            failure(LocalServiceProblem.UNAVAILABLE); return
        }
        if (result is LocalSerialPublicationResult.Review && preview != null) {
            val verified = verifySerialPublicationReviewPayload(result.review.displayAction, preview)
            currentCoroutineContext().ensureActive()
            if (!owns()) return
            if (!verified) { failure(LocalServiceProblem.UNAVAILABLE); return }
        }
        when (result) {
            is LocalSerialPublicationResult.Review -> {
                original = id; review = result.review; completed = null
                login = result.review.displayAction.headLogin; secret = ""; confirmed = false; held = false
            }
            is LocalSerialPublicationResult.Completed -> {
                original = id; completed = result.publication; review = null
                login = ""; secret = ""; confirmed = false; held = true
            }
            is LocalSerialPublicationResult.Unavailable -> failure(result.problem, result.nativeReason)
        }
    }
    fun run(statusRead: Boolean = false, body: suspend (markStaged: () -> Unit) -> Unit) {
        if (!statusRead && !ready()) return
        var stagedCompleted = false
        problem = null
        localWorking = true
        latestGuard(drafts.hasDraft || review != null, true)
        work = effectiveWorkHost.launch(
            cardKey = cardWorkKey,
            onFinally = {
                if (owns()) {
                    localWorking = false; work = null; latestGuard(drafts.hasDraft || review != null, false)
                    if (stagedCompleted || refreshPending) { refreshPending = false; latestStaged(runtime.navigator.token()) }
                } else if (!alive && entryOwns()) {
                    localWorking = false; work = null
                    latestGuard(drafts.hasDraft, false)
                    if (stagedCompleted) latestStaged(runtime.navigator.token())
                }
            },
        ) {
            try { body { stagedCompleted = true }; currentCoroutineContext().ensureActive() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { if (owns()) failure(LocalServiceProblem.UNAVAILABLE) }
        }
        if (work == null) {
            localWorking = false
            latestGuard(drafts.hasDraft || review != null, false)
        }
    }
    fun retire() {
        alive = false; val job = work; work = null
        secret = ""; login = ""; confirmed = false; review = null; completed = null; status = null; problem = null; notice = null; localWorking = false; refreshPending = false
        effectiveWorkHost.cancel(cardWorkKey)
        job?.cancel()
    }
    fun detachOnScroll() {
        alive = false
        secret = ""; login = ""; confirmed = false; review = null; completed = null; status = null; problem = null; notice = null; localWorking = false; refreshPending = false
    }
    DisposableEffect(session, token.entryId, attachment, identity) {
        alive = true
        val release = drafts.lifetime.attach(identity, ::retire)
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
    LaunchedEffect(drafts.hasDraft, review != null, working) {
        if (owns()) latestGuard(drafts.hasDraft || review != null, working)
    }
    var statusRequested by remember(identity) { mutableStateOf(false) }
    fun readStatus() {
        if (!owns() || !runtime.navigator.isStructurallyCurrent(latestToken) || working || !latestParent) return
        run(statusRead = true) {
                val result = gateway.status(); currentCoroutineContext().ensureActive()
                if (owns()) when (result) {
                    is LocalSerialPublicationStatusResult.Available -> { status = result.status; page = 0; drafts.lifetime.accessObserved() }
                    is LocalSerialPublicationStatusResult.Unavailable -> failure(result.problem)
                }
            }
        statusRequested = work != null || status != null
    }
    val statusPhase = effectiveWorkHost.LoadPublicationStatus(
        runtime, token, identity, cardWorkKey, parentReady, drafts.lifetime.accessDenied,
        statusRequested, status != null, working,
    ) { readStatus() }
    val loadingStatus = statusPhase == PublicationStatusState.Idle || statusPhase == PublicationStatusState.Loading
    PosCard {
        CardHeading(
            title = posText(Res.string.pos_admin_original_local_serial_registration_en, Res.string.pos_admin_original_local_serial_registration_ar),
            subtitle = posText(Res.string.pos_admin_signing_does_not_activate_or_receive_en, Res.string.pos_admin_signing_does_not_activate_or_receive_ar),
        )
        problem?.let { Notice(localProblem(it), caution = true, code = "POS-CAT-027", screen = "catalog.serial_registration") }
        notice?.let { Notice(language.text(it), info = true, screen = "catalog.serial_registration") }
        if (stagedNeedsPending) {
            PosPrimaryButton(
                text = posText(Res.string.pos_w12_b3_open_pending_actions_en, Res.string.pos_w12_b3_open_pending_actions_ar),
                glyph = Glyph.PENDING,
                onClick = { runtime.openPendingDrawer() },
                enabled = !working,
            )
        }
        PosFixedProgressSlot(visible = working || loadingStatus)
        if (review == null && completed == null && original == null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PosSecondaryButton(
                    text = posText(Res.string.pos_admin_read_retained_originals_en, Res.string.pos_admin_read_retained_originals_ar),
                    glyph = Glyph.REFRESH,
                    onClick = { readStatus() },
                    enabled = ready(),
                )
                PosSecondaryButton(
                    text = posText(Res.string.pos_admin_review_the_sole_original_company_aut_en, Res.string.pos_admin_review_the_sole_original_company_aut_ar),
                    onClick = { run { val result = gateway.prepareAuthority(); if (owns()) adopt(result) } },
                    enabled = ready() && latestStart && !drafts.lifetime.accessDenied && !editor.dirty,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PosSecondaryButton(
                    text = posText(Res.string.pos_w12_b3_pick_product_en, Res.string.pos_w12_b3_pick_product_ar),
                    glyph = Glyph.SEARCH,
                    onClick = { if (ready() && editor.frozen == null) skuPickerVisible = true },
                    enabled = ready() && editor.frozen == null,
                )
                selectedSkuLabel?.let { label ->
                    StatusPill(
                        text = posResolvedText(language, Res.string.pos_w12_b3_selected_product_label_en, Res.string.pos_w12_b3_selected_product_label_ar, label),
                        info = true,
                    )
                }
            }
            OutlinedTextField(
                value = editor.skuId,
                onValueChange = { if (ready() && editor.frozen == null) { editor = editor.copy(skuId = it, source = null); selectedSkuLabel = null } },
                label = { Text(posText(Res.string.pos_admin_current_serial_tracked_sku_id_en, Res.string.pos_admin_current_serial_tracked_sku_id_ar)) },
                enabled = ready() && editor.frozen == null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            ExpandableDetailsSection(
                title = posText(Res.string.pos_w12_b3_advanced_id_en, Res.string.pos_w12_b3_advanced_id_ar),
                subtitle = effectiveRegistrationId.takeLast(12),
                initiallyExpanded = false,
            ) {
                OutlinedTextField(
                    value = effectiveRegistrationId,
                    onValueChange = { if (ready() && editor.frozen == null) editor = editor.copy(registrationId = it, source = null) },
                    label = { Text(posText(Res.string.pos_admin_registration_id_en, Res.string.pos_admin_registration_id_ar)) },
                    enabled = ready() && editor.frozen == null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                PosSecondaryButton(
                    text = posText(Res.string.pos_w12_b3_regenerate_id_en, Res.string.pos_w12_b3_regenerate_id_ar),
                    glyph = Glyph.REFRESH,
                    onClick = {
                        if (ready() && editor.frozen == null) {
                            val fresh = DomainId.random()
                            generatedRegistrationId = fresh
                            editor = editor.copy(registrationId = fresh.value, source = null)
                        }
                    },
                    enabled = ready() && editor.frozen == null,
                )
            }
            PosSecondaryButton(
                text = posText(Res.string.pos_admin_load_exact_native_current_sku_and_pr_en, Res.string.pos_admin_load_exact_native_current_sku_and_pr_ar),
                onClick = {
                    val regId = editor.registrationId.ifBlank { generatedRegistrationId.value }
                    val preparedEditor = if (editor.registrationId.isBlank()) editor.copy(registrationId = regId) else editor
                    if (preparedEditor != editor) editor = preparedEditor
                    run {
                        val input = preparedEditor
                        val parsedReg = try { DomainId(input.registrationId) } catch (_: IllegalArgumentException) { failure(LocalServiceProblem.INVALID_INPUT); return@run }
                        val parsedSku = try { DomainId(input.skuId) } catch (_: IllegalArgumentException) { failure(LocalServiceProblem.INVALID_INPUT); return@run }
                        val result = gateway.status(parsedReg, parsedSku)
                        currentCoroutineContext().ensureActive()
                        if (owns() && editor == input) when (result) {
                            is LocalSerialPublicationStatusResult.Available -> {
                                val source = result.status.source ?: return@run
                                if (source.registrationId != parsedReg || source.skuId != parsedSku) { failure(LocalServiceProblem.UNAVAILABLE); return@run }
                                editor = input.copy(source = source, serialCode = source.previousDefinition?.serialCode ?: input.serialCode)
                                status = result.status; drafts.lifetime.accessObserved()
                            }
                            is LocalSerialPublicationStatusResult.Unavailable -> failure(result.problem)
                        }
                    }
                },
                enabled = ready() && latestStart && !drafts.lifetime.accessDenied && editor.frozen == null && editor.skuId.isNotBlank(),
            )
            editor.source?.let { source ->
                Notice(
                    posResolvedText(language, Res.string.pos_admin_pinned_sku_publication_next_revision_en, Res.string.pos_admin_pinned_sku_publication_next_revision_ar, source.skuPublicationId.value, source.nextRevision?.value),
                    info = true,
                )
            }
            OutlinedTextField(
                value = editor.serialCode,
                onValueChange = { if (ready() && editor.frozen == null && editor.source?.previous == null) editor = editor.copy(serialCode = it) },
                label = { Text(posText(Res.string.pos_admin_exact_serial_code_case_and_zeros_pre_en, Res.string.pos_admin_exact_serial_code_case_and_zeros_pre_ar)) },
                enabled = ready() && editor.frozen == null && editor.source?.previous == null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            PosEpochMillisDateTimePickerField(
                valueEpochMillis = editor.from.toLongOrNull(),
                onValueChange = { millis ->
                    if (ready() && editor.frozen == null) editor = editor.copy(from = millis?.toString().orEmpty())
                },
                label = posText(Res.string.pos_w12_b3_valid_from_label_en, Res.string.pos_w12_b3_valid_from_label_ar),
                enabled = ready() && editor.frozen == null,
                allowNoExpiry = false,
                showNowChip = true,
            )
            PosEpochMillisDateTimePickerField(
                valueEpochMillis = editor.until.toLongOrNull(),
                onValueChange = { millis ->
                    if (ready() && editor.frozen == null) editor = editor.copy(until = millis?.toString().orEmpty())
                },
                label = posText(Res.string.pos_w12_b3_valid_until_label_en, Res.string.pos_w12_b3_valid_until_label_ar),
                enabled = ready() && editor.frozen == null,
                allowNoExpiry = true,
                showNowChip = true,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PosPrimaryButton(
                    text = posText(Res.string.pos_admin_prepare_exact_registration_review_en, Res.string.pos_admin_prepare_exact_registration_review_ar),
                    glyph = Glyph.CHECK,
                    onClick = {
                        val regId = editor.registrationId.ifBlank { generatedRegistrationId.value }
                        val preparedEditor = if (editor.registrationId.isBlank()) editor.copy(registrationId = regId) else editor
                        if (preparedEditor != editor) editor = preparedEditor
                        run {
                            val draft = try { preparedEditor.draft() } catch (_: IllegalArgumentException) { failure(LocalServiceProblem.INVALID_INPUT); return@run }
                            editor = preparedEditor.copy(frozen = draft)
                            val result = gateway.prepare(draft); currentCoroutineContext().ensureActive()
                            if (owns()) {
                                if (result is LocalSerialPublicationResult.Unavailable && result.unsignedInputMayChange && original == null)
                                    editor = editor.copy(frozen = null)
                                adopt(result)
                            }
                        }
                    },
                    enabled = ready() && latestStart && !drafts.lifetime.accessDenied && editor.source?.nextRevision != null,
                )
                if (editor.frozen == null) PosSecondaryButton(
                    text = posText(Res.string.pos_admin_discard_unsigned_input_en, Res.string.pos_admin_discard_unsigned_input_ar),
                    onClick = {
                        if (ready()) {
                            editor = SerialRegistrationEditor()
                            generatedRegistrationId = DomainId.random()
                            selectedSkuLabel = null
                        }
                    },
                    enabled = ready(),
                )
            }
            status?.references?.drop(page * 8)?.take(8)?.forEach { ref ->
                val kindLabel = if (ref.kind == CompanyBusinessPublicationKind.SERIAL_AUTHORITY_V1) {
                    posResolvedText(language, Res.string.pos_w12_b3_serial_kind_authority_en, Res.string.pos_w12_b3_serial_kind_authority_ar)
                } else {
                    posResolvedText(language, Res.string.pos_w12_b3_serial_kind_registration_en, Res.string.pos_w12_b3_serial_kind_registration_ar)
                }
                PosSecondaryButton(
                    text = "$kindLabel #${ref.entityId.value.takeLast(6).uppercase()} · ${language.text(ref.phase.authoringLabel())}",
                    onClick = { run { original = ref.originalActionId; held = ref.phase != CompanyBusinessPublicationPhase.PREPARED; val result = gateway.review(ref.originalActionId); if (owns()) adopt(result, ref.originalActionId) } },
                    enabled = ready(),
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (page > 0) PosSecondaryButton(text = posText(Res.string.pos_admin_previous_en, Res.string.pos_admin_previous_ar), onClick = { if (ready()) page-- }, enabled = ready())
                if ((page + 1) * 8 < (status?.references?.size ?: 0)) PosSecondaryButton(text = posText(Res.string.pos_admin_next_en, Res.string.pos_admin_next_ar), onClick = { if (ready()) page++ }, enabled = ready())
            }
        }
        review?.let { selected ->
            Text(posResolvedText(language, Res.string.pos_admin_original_action_signing_key_en, Res.string.pos_admin_original_action_signing_key_ar, selected.displayAction.originalActionId.value, selected.displayAction.signingKeyId.value))
            Text(posResolvedText(language, Res.string.pos_admin_content_digest_root_fingerprint_en, Res.string.pos_admin_content_digest_root_fingerprint_ar, selected.displayAction.proposal.contentDigest.value, selected.displayAction.rootFingerprint))
            SerialPublicationPreview(selected.preview)
            OutlinedTextField(login, { if (ready() && !held) login = it }, label = { Text(posText(Res.string.pos_admin_head_login_en, Res.string.pos_admin_head_login_ar)) }, enabled = ready() && !held, singleLine = true, modifier = Modifier.fillMaxWidth())
            PosPasswordField(
                value = secret,
                onValueChange = { if (ready() && !held) secret = it },
                label = posText(Res.string.pos_admin_head_password_never_saved_en, Res.string.pos_admin_head_password_never_saved_ar),
                enabled = ready() && !held,
            )
            ConfirmRow(
                label = posResolvedText(language, Res.string.pos_admin_i_reviewed_this_exact_immutable_publ_en, Res.string.pos_admin_i_reviewed_this_exact_immutable_publ_ar),
                checked = confirmed,
                enabled = ready() && !held,
            ) { confirmed = it }
            PosPrimaryButton(
                text = posResolvedText(language, Res.string.pos_admin_approve_exact_original_en, Res.string.pos_admin_approve_exact_original_ar),
                glyph = Glyph.SHIELD,
                onClick = {
                    val selectedLogin = login
                    val buffer = secret.toCharArray()
                    secret = ""; confirmed = false
                    var launched = false
                    try {
                        run {
                            held = true
                            try {
                                val result = gateway.approve(selected, selectedLogin, buffer)
                                currentCoroutineContext().ensureActive()
                                if (owns()) adopt(result, selected.displayAction.originalActionId)
                            } finally {
                                buffer.fill('\u0000')
                            }
                        }
                        val active = work
                        if (active != null) {
                            launched = true
                            active.invokeOnCompletion { buffer.fill('\u0000') }
                        }
                    } finally {
                        if (!launched) buffer.fill('\u0000')
                    }
                },
                enabled = ready() && !held && confirmed && login.isNotBlank() && secret.isNotEmpty(),
            )
        }
        original?.let { id ->
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PosSecondaryButton(text = posResolvedText(language, Res.string.pos_admin_re_read_original_en, Res.string.pos_admin_re_read_original_ar, id), onClick = { run { val result = gateway.review(id); if (owns()) adopt(result, id) } }, enabled = ready())
                PosSecondaryButton(text = posResolvedText(language, Res.string.pos_admin_recover_original_completion_only_en, Res.string.pos_admin_recover_original_completion_only_ar), onClick = { run { val result = gateway.completed(id); if (owns()) adopt(result, id) } }, enabled = ready())
            }
        }
        completed?.let { selected ->
            SerialPublicationPreview(selected.preview)
            if (selected.preview is LocalSerialPublicationPreview.Registration) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosPrimaryButton(
                        text = posText(Res.string.pos_w12_b3_activate_now_en, Res.string.pos_w12_b3_activate_now_ar),
                        glyph = Glyph.CHECK,
                        onClick = {
                            run { markStaged ->
                                val result = gateway.stageActivation(selected.originalActionId); currentCoroutineContext().ensureActive()
                                val entryOwned = entryOwns()
                                when (result) {
                                    is LocalStageResult.Staged -> {
                                        if (result.operation.operationId != OperationId(selected.originalActionId.value) || result.operation.action != LocalAction.SERIAL_REGISTRATION_ACTIVATE) {
                                            if (owns()) failure(LocalServiceProblem.UNAVAILABLE)
                                            return@run
                                        }
                                        val submitted = session.workflows.submit(result.operation.operationId)
                                        currentCoroutineContext().ensureActive()
                                        val liveDone = submitted is LocalOperationResult.Recorded &&
                                            session.workflows.acknowledgeRecorded(submitted.operationId) is LocalAcknowledgementResult.Acknowledged &&
                                            submitted.decision == LocalRecordedDecision.APPLIED
                                        runtime.notifyPendingChanged()
                                        if (entryOwned) {
                                            original = null; editor = SerialRegistrationEditor()
                                            generatedRegistrationId = DomainId.random(); selectedSkuLabel = null
                                            markStaged()
                                        }
                                        if (owns()) {
                                            review = null; completed = null
                                            stagedNeedsPending = !liveDone
                                            notice = if (liveDone) {
                                                posLocalText(Res.string.pos_w12_b3_activated_live_en, Res.string.pos_w12_b3_activated_live_ar)
                                            } else {
                                                posLocalText(Res.string.pos_w12_b3_activation_pending_notice_en, Res.string.pos_w12_b3_activation_pending_notice_ar)
                                            }
                                            refreshPending = true
                                        }
                                    }
                                    is LocalStageResult.Uncertain -> {
                                        if (result.operationId != OperationId(selected.originalActionId.value)) {
                                            if (owns()) failure(LocalServiceProblem.UNAVAILABLE)
                                        } else {
                                            runtime.notifyPendingChanged()
                                            if (owns()) {
                                                failure(result.accessProblem ?: LocalServiceProblem.STORAGE_UNCERTAIN)
                                                stagedNeedsPending = result.accessProblem == null
                                            }
                                            if (result.accessProblem == null) {
                                                if (entryOwned) markStaged()
                                                if (owns()) refreshPending = true
                                            }
                                        }
                                    }
                                    is LocalStageResult.NotStaged -> if (owns()) failure(result.problem)
                                }
                            }
                        },
                        enabled = ready(),
                    )
                    PosSecondaryButton(
                        text = posResolvedText(language, Res.string.pos_admin_save_separate_exact_activation_en, Res.string.pos_admin_save_separate_exact_activation_ar),
                        onClick = { run { markStaged ->
                            val result = gateway.stageActivation(selected.originalActionId); currentCoroutineContext().ensureActive()
                            val entryOwned = entryOwns()
                            when (result) {
                                is LocalStageResult.Staged -> {
                                    if (result.operation.operationId != OperationId(selected.originalActionId.value) || result.operation.action != LocalAction.SERIAL_REGISTRATION_ACTIVATE) {
                                        if (owns()) failure(LocalServiceProblem.UNAVAILABLE)
                                        return@run
                                    }
                                    runtime.notifyPendingChanged()
                                    if (entryOwned) {
                                        original = null; editor = SerialRegistrationEditor()
                                        generatedRegistrationId = DomainId.random(); selectedSkuLabel = null
                                        markStaged()
                                    }
                                    if (owns()) {
                                        review = null; completed = null
                                        stagedNeedsPending = true
                                        notice = posLocalText(Res.string.pos_admin_exact_activation_saved_explicitly_re_en, Res.string.pos_admin_exact_activation_saved_explicitly_re_ar)
                                        refreshPending = true
                                    }
                                }
                                is LocalStageResult.Uncertain -> {
                                    if (result.operationId != OperationId(selected.originalActionId.value)) {
                                        if (owns()) failure(LocalServiceProblem.UNAVAILABLE)
                                    } else {
                                        runtime.notifyPendingChanged()
                                        if (owns()) {
                                            failure(result.accessProblem ?: LocalServiceProblem.STORAGE_UNCERTAIN)
                                            stagedNeedsPending = result.accessProblem == null
                                        }
                                        if (result.accessProblem == null) {
                                            if (entryOwned) markStaged()
                                            if (owns()) refreshPending = true
                                        }
                                    }
                                }
                                is LocalStageResult.NotStaged -> if (owns()) failure(result.problem)
                            }
                        } },
                        enabled = ready(),
                    )
                }
            } else PosSecondaryButton(
                text = posResolvedText(language, Res.string.pos_admin_continue_to_registration_en, Res.string.pos_admin_continue_to_registration_ar),
                onClick = { if (ready()) { original = null; completed = null; editor = SerialRegistrationEditor(); held = false } },
                enabled = ready(),
            )
        }
    }

    PosSearchablePickerSheet(
        visible = skuPickerVisible,
        title = posText(Res.string.pos_w12_b3_pick_serial_sku_title_en, Res.string.pos_w12_b3_pick_serial_sku_title_ar),
        options = skuOptions,
        selectedIds = editor.skuId.takeIf { it.isNotBlank() }?.let { setOf(it) } ?: emptySet(),
        onOptionClick = { opt ->
            if (ready() && editor.frozen == null) {
                editor = editor.copy(skuId = opt.value.reference.id.value, source = null)
                selectedSkuLabel = opt.title
            }
        },
        onDismissRequest = { skuPickerVisible = false },
        query = skuSearchQuery,
        onQueryChange = { skuSearchQuery = it },
        loading = skuOptionsLoading,
        hasMore = skuNextCursor != null,
        loadingMore = skuLoadingMore,
        onLoadMore = {
            val cursor = skuNextCursor ?: return@PosSearchablePickerSheet
            if (skuLoadingMore || skuOptionsLoading) return@PosSearchablePickerSheet
            skuLoadingMore = true
            fallbackScope.launch {
                try {
                    val loaded = runCatching {
                        session.workflows.read(
                            LocalWorkflowQuery(
                                LocalWorkflow.CATALOG,
                                search = skuSearchQuery.trim(),
                                cursor = cursor,
                            ),
                        )
                    }.onFailure { if (it is CancellationException) throw it }.getOrNull()
                    val availablePage = (loaded as? LocalReadResult.Available)?.page
                    if (availablePage != null) {
                        val nextOpts = toSerialPickerOptions(availablePage.records)
                        skuOptions = (skuOptions + nextOpts).distinctBy { it.id }
                        skuNextCursor = availablePage.nextCursor
                    }
                } finally {
                    skuLoadingMore = false
                }
            }
        },
        emptyTitle = posText(Res.string.pos_w12_b3_no_serial_products_en, Res.string.pos_w12_b3_no_serial_products_ar),
    )
}
