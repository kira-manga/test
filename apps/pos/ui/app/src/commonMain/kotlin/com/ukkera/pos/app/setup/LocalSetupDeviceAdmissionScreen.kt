package com.ukkera.pos.app.setup

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.BilingualRtlFormatting
import com.ukkera.pos.app.ui.CanvasBg
import com.ukkera.pos.app.ui.CardHeading
import com.ukkera.pos.app.ui.Glyph
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.Mint
import com.ukkera.pos.app.ui.Notice
import com.ukkera.pos.app.ui.OnMint
import com.ukkera.pos.app.ui.PosCard
import com.ukkera.pos.app.ui.PosEmptyState
import com.ukkera.pos.app.ui.PosInfoDetailsButton
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.PosSecondaryButton
import com.ukkera.pos.app.ui.PosTechnicalDetailEntry
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.app.ui.PosWizardStepper
import com.ukkera.pos.app.ui.PrimaryEmerald
import com.ukkera.pos.app.ui.ReviewField
import com.ukkera.pos.app.ui.ScopeDetails
import com.ukkera.pos.app.ui.SectionHeading
import com.ukkera.pos.app.ui.StatusPill
import com.ukkera.pos.app.ui.SurfaceWhite
import com.ukkera.pos.app.ui.sanitizeDisplayTitle
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalDeviceAdmission
import com.ukkera.pos.security.LocalDevicePairingPhase
import com.ukkera.pos.security.LocalDeviceReadmissionModeV1
import com.ukkera.pos.security.LocalProvisioningAction
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText

/** Original DATA review and separate explicit decisions. The actual native Master owns effects. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun LocalSetupDeviceAdmissionScreen(
    controller: LocalSetupController,
    view: LocalSetupView,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    modifier: Modifier,
    onBack: (() -> Unit)?,
    embeddedInSheet: Boolean = false,
) {
    if (embeddedInSheet) {
        LocalSetupDeviceAdmissionContent(
            controller = controller,
            view = view,
            language = language,
            modifier = modifier,
            embeddedInSheet = true,
        )
        return
    }
    val selected = view.deviceAdmission
    val blockedId = view.deviceAdmissions?.unresolvedActionId
    val enabled = view.work == null && view.localClientConnected
    val canReturn = blockedId == null && (selected == null || !selected.headAttempted && !selected.admissionAttempted ||
        selected.stage == LocalSetupDeviceAdmissionStage.APPROVED && !selected.admissionAttempted ||
        selected.stage in setOf(LocalSetupDeviceAdmissionStage.APPLIED, LocalSetupDeviceAdmissionStage.KNOWN_NO_EFFECT))
    CompositionLocalProvider(LocalAppLanguage provides language, LocalLayoutDirection provides language.direction) {
        PosTheme {
            Surface(modifier.fillMaxSize(), color = CanvasBg) {
                Column(Modifier.fillMaxSize()) {
                    val backToSetup = canReturn && enabled
                    SetupToolbar(
                        controller = controller,
                        language = language,
                        change = onLanguageChange,
                        back = if (backToSetup) controller::closeDeviceAdmissions else onBack,
                        title = posText(Res.string.pos_setup_manage_devices_en, Res.string.pos_setup_manage_devices_ar),
                        lockOnBack = !backToSetup,
                    )
                    LocalSetupDeviceAdmissionContent(
                        controller = controller,
                        view = view,
                        language = language,
                        modifier = Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().imePadding(),
                        embeddedInSheet = false,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun LocalSetupDeviceAdmissionContent(
    controller: LocalSetupController,
    view: LocalSetupView,
    language: AppLanguage,
    modifier: Modifier = Modifier,
    embeddedInSheet: Boolean = true,
) {
    val selected = view.deviceAdmission
    val originals = view.deviceAdmissions?.originals.orEmpty()
    val blockedId = view.deviceAdmissions?.unresolvedActionId
    val enabled = view.work == null && view.localClientConnected
    val canReturn = blockedId == null && (selected == null || !selected.headAttempted && !selected.admissionAttempted ||
        selected.stage == LocalSetupDeviceAdmissionStage.APPROVED && !selected.admissionAttempted ||
        selected.stage in setOf(LocalSetupDeviceAdmissionStage.APPLIED, LocalSetupDeviceAdmissionStage.KNOWN_NO_EFFECT))
    val listState = rememberLazyListState()
    val confirm = selected?.takeIf { enabled && it.stage == LocalSetupDeviceAdmissionStage.APPROVED &&
        it.requested?.sdkIdentity != null && !it.admissionAttempted }
    val showStatus = view.work != null || view.problem != null
    LaunchedEffect(confirm?.reviewId, showStatus) {
        if (confirm != null) {
            val statusCount = if (showStatus) 1 else 0
            listState.scrollToItem(statusCount + 1 + originals.size)
        }
    }
    CompositionLocalProvider(LocalAppLanguage provides language, LocalLayoutDirection provides language.direction) {
        Box(modifier, contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier
                    .widthIn(max = 860.dp)
                    .let { base -> if (embeddedInSheet) base.fillMaxWidth() else base.fillMaxSize() }
                    .padding(if (embeddedInSheet) 4.dp else 20.dp),
                state = listState,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (showStatus) {
                    stickyHeader(key = "admission-status") {
                        Surface(Modifier.fillMaxWidth(), color = SurfaceWhite, shape = RoundedCornerShape(14.dp)) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                view.work?.let {
                                    CircularProgressIndicator()
                                    Text(workText(it), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                                }
                                view.problem?.let { Notice(problemText(it), caution = true,
                                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, code = "POS-SET-011", screen = "setup.device.admission.screen") }
                            }
                        }
                    }
                }
                item(key = "admission-header") {
                    val wizardStep = when (selected?.stage) {
                        null -> 0
                        LocalSetupDeviceAdmissionStage.HEAD_REVIEW,
                        LocalSetupDeviceAdmissionStage.TARGET_NOT_READY,
                        LocalSetupDeviceAdmissionStage.ORIGINAL_UNAVAILABLE,
                        -> 1
                        LocalSetupDeviceAdmissionStage.APPROVED,
                        LocalSetupDeviceAdmissionStage.APPROVAL_UNRESOLVED,
                        LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED,
                        -> 2
                        LocalSetupDeviceAdmissionStage.APPLIED,
                        LocalSetupDeviceAdmissionStage.KNOWN_NO_EFFECT,
                        -> 3
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        LocalSetupCompositionNotice(controller)
                        PosWizardStepper(
                            steps = listOf(
                                posText(Res.string.pos_w17_stp_step_select_en, Res.string.pos_w17_stp_step_select_ar),
                                posText(Res.string.pos_w17_stp_step_review_en, Res.string.pos_w17_stp_step_review_ar),
                                posText(Res.string.pos_w17_stp_step_approve_en, Res.string.pos_w17_stp_step_approve_ar),
                                posText(Res.string.pos_w17_stp_step_finish_en, Res.string.pos_w17_stp_step_finish_ar),
                            ),
                            currentStepIndex = wizardStep,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SectionHeading(
                                posText(Res.string.pos_setup_approve_admit_device_en, Res.string.pos_setup_approve_admit_device_ar),
                                posText(Res.string.pos_setup_review_the_pairing_request_approve_a_en, Res.string.pos_setup_review_the_pairing_request_approve_a_ar),
                                modifier = Modifier.weight(1f),
                            )
                            val nativeEntries = buildList {
                                view.native?.let { native ->
                                    add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_original_branch_installation_en, Res.string.pos_setup_original_branch_installation_ar), native.installationId.value))
                                    add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_original_cohost_device_en, Res.string.pos_setup_original_cohost_device_ar), native.deviceId.value))
                                    add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_branch_en, Res.string.pos_setup_branch_ar), native.branchId.value))
                                }
                            }
                            PosInfoDetailsButton(
                                title = posText(Res.string.pos_w17_stp_security_details_en, Res.string.pos_w17_stp_security_details_ar),
                                subtitle = posText(Res.string.pos_w17_stp_security_details_sub_en, Res.string.pos_w17_stp_security_details_sub_ar),
                                entries = nativeEntries,
                                closeLabel = posText(Res.string.pos_w18_stp_details_close_en, Res.string.pos_w18_stp_details_close_ar),
                                copyLabel = posText(Res.string.pos_w18_stp_details_copy_en, Res.string.pos_w18_stp_details_copy_ar),
                                copiedLabel = posText(Res.string.pos_w18_stp_details_copied_en, Res.string.pos_w18_stp_details_copied_ar),
                                extraContent = {
                                    Notice(posText(Res.string.pos_setup_select_an_actual_retained_native_ori_en, Res.string.pos_setup_select_an_actual_retained_native_ori_ar))
                                },
                            )
                        }
                        if (originals.isEmpty()) {
                            PosEmptyState(
                                glyph = Glyph.DEVICES,
                                title = posText(Res.string.pos_setup_no_pending_device_pairing_requests_f_en, Res.string.pos_setup_no_pending_device_pairing_requests_f_ar),
                            )
                        }
                        blockedId?.let { id ->
                            PosCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(Modifier.weight(1f)) {
                                        Notice(posText(Res.string.pos_setup_resolve_only_this_original_another_s_en, Res.string.pos_setup_resolve_only_this_original_another_s_ar), info = true)
                                    }
                                    PosInfoDetailsButton(
                                        title = posText(Res.string.pos_w17_stp_security_details_en, Res.string.pos_w17_stp_security_details_ar),
                                        entries = listOf(
                                            PosTechnicalDetailEntry(
                                                label = posText(Res.string.pos_setup_original_requiring_read_only_recover_en, Res.string.pos_setup_original_requiring_read_only_recover_ar),
                                                value = id.value,
                                            ),
                                        ),
                                        closeLabel = posText(Res.string.pos_w18_stp_details_close_en, Res.string.pos_w18_stp_details_close_ar),
                                        copyLabel = posText(Res.string.pos_w18_stp_details_copy_en, Res.string.pos_w18_stp_details_copy_ar),
                                        copiedLabel = posText(Res.string.pos_w18_stp_details_copied_en, Res.string.pos_w18_stp_details_copied_ar),
                                    )
                                }
                            }
                        }
                        PosSecondaryButton(
                            text = posText(Res.string.pos_setup_read_retained_originals_again_en, Res.string.pos_setup_read_retained_originals_again_ar),
                            onClick = controller::openDeviceAdmissions,
                            enabled = enabled,
                            glyph = Glyph.REFRESH,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                itemsIndexed(
                    originals,
                    key = { _, orig -> "original-${orig.originalActionId.value}" },
                    contentType = { _, _ -> "admission-original" },
                ) { index, original ->
                    val deviceTitle = posText(
                        Res.string.pos_w18_stp_device_numbered_en,
                        Res.string.pos_w18_stp_device_numbered_ar,
                        LocalAppLanguage.current.digits((index + 1).toString()),
                    )
                    PosCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CardHeading(
                                deviceTitle,
                                modifier = Modifier.weight(1f),
                            )
                            StatusPill(
                                text = deviceAdmissionNativePhaseText(original.phase),
                                info = original.phase == LocalDevicePairingPhase.APPROVED,
                            )
                            PosInfoDetailsButton(
                                title = posText(Res.string.pos_w18_stp_admission_details_title_en, Res.string.pos_w18_stp_admission_details_title_ar),
                                subtitle = posText(Res.string.pos_w17_stp_security_details_sub_en, Res.string.pos_w17_stp_security_details_sub_ar),
                                entries = listOf(
                                    PosTechnicalDetailEntry(posText(Res.string.pos_setup_original_action_en, Res.string.pos_setup_original_action_ar), original.originalActionId.value),
                                    PosTechnicalDetailEntry(posText(Res.string.pos_admin_original_request_en, Res.string.pos_admin_original_request_ar), original.originalRequestId.value),
                                    PosTechnicalDetailEntry(posText(Res.string.pos_setup_exact_target_device_en, Res.string.pos_setup_exact_target_device_ar), original.deviceId.value),
                                    PosTechnicalDetailEntry(posText(Res.string.pos_setup_native_target_key_id_en, Res.string.pos_setup_native_target_key_id_ar), original.keyId.value),
                                ),
                                closeLabel = posText(Res.string.pos_w18_stp_details_close_en, Res.string.pos_w18_stp_details_close_ar),
                                copyLabel = posText(Res.string.pos_w18_stp_details_copy_en, Res.string.pos_w18_stp_details_copy_ar),
                                copiedLabel = posText(Res.string.pos_w18_stp_details_copied_en, Res.string.pos_w18_stp_details_copied_ar),
                            )
                        }
                        PosPrimaryButton(
                            text = posText(Res.string.pos_setup_inspect_only_this_original_en, Res.string.pos_setup_inspect_only_this_original_ar),
                            onClick = { controller.inspectDeviceAdmission(original.originalActionId) },
                            enabled = enabled && (blockedId == null || blockedId == original.originalActionId),
                            glyph = Glyph.CHEVRON_RIGHT,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (original.phase == LocalDevicePairingPhase.APPROVED) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                PosSecondaryButton(
                                    text = posText(Res.string.pos_setup_review_reinstating_this_device_en, Res.string.pos_setup_review_reinstating_this_device_ar),
                                    onClick = {
                                        controller.beginDeviceReadmission(
                                            original.deviceId,
                                            com.ukkera.pos.security.LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL,
                                        )
                                    },
                                    enabled = enabled && blockedId == null,
                                )
                                PosSecondaryButton(
                                    text = posText(Res.string.pos_setup_review_an_explicit_replacement_en, Res.string.pos_setup_review_an_explicit_replacement_ar),
                                    onClick = {
                                        controller.beginDeviceReadmission(
                                            original.deviceId,
                                            com.ukkera.pos.security.LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL,
                                        )
                                    },
                                    enabled = enabled && blockedId == null,
                                )
                            }
                        }
                    }
                }
                if (selected != null) {
                    item(key = "admission-selected-original") {
                        val activeCourier = view.freshDevicePairing?.lanCourier
                        val courierMatchesSelected = activeCourier != null &&
                            view.freshDevicePairing?.challenge?.originalActionId == selected.originalActionId
                        val selectedIndex = originals.indexOfFirst { it.originalActionId == selected.originalActionId }
                        val selectedFallback = if (selectedIndex >= 0) {
                            posText(
                                Res.string.pos_w18_stp_device_numbered_en,
                                Res.string.pos_w18_stp_device_numbered_ar,
                                LocalAppLanguage.current.digits((selectedIndex + 1).toString()),
                            )
                        } else {
                            posText(Res.string.pos_w18_stp_device_selected_en, Res.string.pos_w18_stp_device_selected_ar)
                        }
                        val selectedDeviceTitle = if (courierMatchesSelected && !activeCourier?.incomingDeviceName.isNullOrBlank()) {
                            sanitizeDisplayTitle(activeCourier!!.incomingDeviceName!!, selectedFallback)
                        } else {
                            selectedFallback
                        }
                        val verificationCode = remember(
                            selected.deviceId,
                            selected.originalActionId,
                            selected.challengeDigest,
                            selected.authorityDigest,
                            selected.requested,
                            view.native,
                            activeCourier,
                            courierMatchesSelected,
                        ) {
                            computeAdmissionVerificationCode(
                                selected = selected,
                                view = view,
                                activeCourier = activeCourier,
                                courierMatchesSelected = courierMatchesSelected,
                            )
                        }
                        val selectedTechnicalEntries = buildList {
                            add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_original_action_en, Res.string.pos_setup_original_action_ar), selected.originalActionId.value))
                            add(PosTechnicalDetailEntry(posText(Res.string.pos_admin_original_request_en, Res.string.pos_admin_original_request_ar), selected.originalRequestId.value))
                            add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_exact_target_device_en, Res.string.pos_setup_exact_target_device_ar), selected.deviceId.value))
                            add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_native_target_key_id_en, Res.string.pos_setup_native_target_key_id_ar), selected.keyId.value))
                            selected.eventId?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_recorded_original_admission_event_en, Res.string.pos_setup_recorded_original_admission_event_ar), it.value)) }
                            add(
                                PosTechnicalDetailEntry(
                                    posText(Res.string.pos_setup_application_head_attempt_marker_en, Res.string.pos_setup_application_head_attempt_marker_ar),
                                    if (selected.headAttempted) posText(Res.string.pos_setup_retained_possibly_started_en, Res.string.pos_setup_retained_possibly_started_ar)
                                    else posText(Res.string.pos_setup_not_retained_by_this_workflow_en, Res.string.pos_setup_not_retained_by_this_workflow_ar),
                                    monospace = false,
                                ),
                            )
                            add(
                                PosTechnicalDetailEntry(
                                    posText(Res.string.pos_setup_application_admission_attempt_marker_en, Res.string.pos_setup_application_admission_attempt_marker_ar),
                                    if (selected.admissionAttempted) posText(Res.string.pos_setup_retained_possibly_started_en, Res.string.pos_setup_retained_possibly_started_ar)
                                    else posText(Res.string.pos_setup_not_retained_by_this_workflow_en, Res.string.pos_setup_not_retained_by_this_workflow_ar),
                                    monospace = false,
                                ),
                            )
                            selected.headName?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_named_company_head_en, Res.string.pos_setup_named_company_head_ar), it, monospace = false)) }
                            selected.headLogin?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_exact_head_login_en, Res.string.pos_setup_exact_head_login_ar), it)) }
                            selected.rootFingerprint?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_original_company_root_fingerprint_en, Res.string.pos_setup_original_company_root_fingerprint_ar), it)) }
                            selected.challengeDigest?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_original_target_challenge_digest_en, Res.string.pos_setup_original_target_challenge_digest_ar), it)) }
                            selected.authorityDigest?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_original_approval_digest_data_only_en, Res.string.pos_setup_original_approval_digest_data_only_ar), it)) }
                        }
                        PosCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CardHeading(
                                    title = selectedDeviceTitle,
                                    subtitle = selected.companyName,
                                    modifier = Modifier.weight(1f),
                                )
                                selected.nativePhase?.let { phase ->
                                    StatusPill(
                                        text = deviceAdmissionNativePhaseText(phase),
                                        info = phase == LocalDevicePairingPhase.APPROVED,
                                    )
                                }
                                PosInfoDetailsButton(
                                    title = posText(Res.string.pos_w18_stp_admission_details_title_en, Res.string.pos_w18_stp_admission_details_title_ar),
                                    subtitle = posText(Res.string.pos_w17_stp_security_details_sub_en, Res.string.pos_w17_stp_security_details_sub_ar),
                                    entries = selectedTechnicalEntries,
                                    closeLabel = posText(Res.string.pos_w18_stp_details_close_en, Res.string.pos_w18_stp_details_close_ar),
                                    copyLabel = posText(Res.string.pos_w18_stp_details_copy_en, Res.string.pos_w18_stp_details_copy_ar),
                                    copiedLabel = posText(Res.string.pos_w18_stp_details_copied_en, Res.string.pos_w18_stp_details_copied_ar),
                                    extraContent = selected.requested?.let { requested ->
                                        {
                                            SectionHeading(posText(Res.string.pos_setup_complete_requested_definition_en, Res.string.pos_setup_complete_requested_definition_ar))
                                            ReviewField(posText(Res.string.pos_setup_exact_pairing_purpose_en, Res.string.pos_setup_exact_pairing_purpose_ar), requested.purpose)
                                            ScopeDetails(requested.request.scope)
                                            val actionLabel = when (requested.request.action) {
                                                LocalProvisioningAction.PROVISION_ACCOUNT -> posText(Res.string.pos_w19_stp_prov_account_en, Res.string.pos_w19_stp_prov_account_ar)
                                                LocalProvisioningAction.ADMIT_DEVICE -> posText(Res.string.pos_w19_stp_prov_admit_device_en, Res.string.pos_w19_stp_prov_admit_device_ar)
                                                LocalProvisioningAction.ACTIVATE_POLICY -> posText(Res.string.pos_w19_stp_prov_activate_policy_en, Res.string.pos_w19_stp_prov_activate_policy_ar)
                                                LocalProvisioningAction.REACTIVATE_ACCOUNT -> posText(Res.string.pos_w19_stp_prov_reactivate_account_en, Res.string.pos_w19_stp_prov_reactivate_account_ar)
                                            }
                                            ReviewField(posText(Res.string.pos_setup_protected_request_action_en, Res.string.pos_setup_protected_request_action_ar), actionLabel, code = false)
                                            ReviewField(posText(Res.string.pos_setup_protected_request_target_en, Res.string.pos_setup_protected_request_target_ar), requested.request.targetId.value)
                                            ReviewField(posText(Res.string.pos_setup_complete_definition_digest_en, Res.string.pos_setup_complete_definition_digest_ar), requested.definitionDigest.value)
                                            ReviewField(posText(Res.string.pos_setup_exact_protected_admission_request_di_en, Res.string.pos_setup_exact_protected_admission_request_di_ar), requested.request.contentDigest.value)
                                            DeviceAdmissionData(
                                                requested.admission,
                                                if (requested.readmission == null) {
                                                    posText(Res.string.pos_setup_requested_revision_zero_admission_en, Res.string.pos_setup_requested_revision_zero_admission_ar)
                                                } else {
                                                    posText(Res.string.pos_setup_requested_readmission_en, Res.string.pos_setup_requested_readmission_ar)
                                                },
                                            )
                                            requested.readmission?.let { input ->
                                                val modeLabel = when (input.mode) {
                                                    LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL -> posText(Res.string.pos_w19_stp_readmission_reinstate_en, Res.string.pos_w19_stp_readmission_reinstate_ar)
                                                    LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL -> posText(Res.string.pos_w19_stp_readmission_replace_en, Res.string.pos_w19_stp_readmission_replace_ar)
                                                }
                                                ReviewField(posText(Res.string.pos_setup_explicit_readmission_mode_en, Res.string.pos_setup_explicit_readmission_mode_ar), modeLabel, code = false)
                                                DeviceAdmissionData(input.retiredAdmission, posText(Res.string.pos_setup_retained_withdrawn_original_en, Res.string.pos_setup_retained_withdrawn_original_ar))
                                                Notice(posText(Res.string.pos_setup_fresh_target_possession_and_named_he_en, Res.string.pos_setup_fresh_target_possession_and_named_he_ar))
                                            }
                                            ReviewField(posText(Res.string.pos_setup_native_target_descriptor_digest_en, Res.string.pos_setup_native_target_descriptor_digest_ar), requested.target.descriptorDigest.value)
                                            ReviewField(posText(Res.string.pos_setup_native_p_256_public_point_en, Res.string.pos_setup_native_p_256_public_point_ar), deviceAdmissionPublicHex(requested.target.copyPublicPoint()))
                                            requested.sdkIdentity?.let { sdk ->
                                                SectionHeading(posText(Res.string.pos_setup_original_native_sdk_association_data_en, Res.string.pos_setup_original_native_sdk_association_data_ar))
                                                Notice(posText(Res.string.pos_setup_native_p_256_admission_identity_and_en, Res.string.pos_setup_native_p_256_admission_identity_and_ar))
                                                ReviewField(posText(Res.string.pos_setup_original_sdk_acquisition_id_en, Res.string.pos_setup_original_sdk_acquisition_id_ar), sdk.originalAcquisitionId.value)
                                                ReviewField(posText(Res.string.pos_setup_original_sdk_preparation_id_en, Res.string.pos_setup_original_sdk_preparation_id_ar), sdk.originalPreparationId.value)
                                                ReviewField(posText(Res.string.pos_setup_complete_native_sdk_descriptor_diges_en, Res.string.pos_setup_complete_native_sdk_descriptor_diges_ar), sdk.descriptorDigest.value)
                                                InstalledIdentityFields(sdkIdentityInstalledApplicationFields(sdk))
                                                ReviewField(posText(Res.string.pos_setup_sdk_appid_en, Res.string.pos_setup_sdk_appid_ar), sdk.appId.value)
                                                ReviewField(posText(Res.string.pos_setup_sdk_peerid_en, Res.string.pos_setup_sdk_peerid_ar), sdk.peerId.value)
                                                ReviewField(posText(Res.string.pos_setup_sdk_x25519_fingerprint_en, Res.string.pos_setup_sdk_x25519_fingerprint_ar), sdk.fingerprint.value)
                                                ReviewField(posText(Res.string.pos_setup_original_sdk_pairing_qr_text_data_en, Res.string.pos_setup_original_sdk_pairing_qr_text_data_ar), sdk.pairingQr)
                                            }
                                            SectionHeading(posText(Res.string.pos_setup_complete_retained_admission_census_en, Res.string.pos_setup_complete_retained_admission_census_ar))
                                            ReviewField(posText(Res.string.pos_setup_original_census_count_en, Res.string.pos_setup_original_census_count_ar), language.digits(requested.retainedAdmissions.size.toString()), code = false)
                                            Notice(posText(Res.string.pos_setup_every_admission_below_is_part_of_thi_en, Res.string.pos_setup_every_admission_below_is_part_of_thi_ar))
                                            requested.retainedAdmissions.forEachIndexed { index, admission ->
                                                DeviceAdmissionData(admission, posText(Res.string.pos_setup_retained_admission_en, Res.string.pos_setup_retained_admission_ar) + language.digits((index + 1).toString()))
                                            }
                                        }
                                    },
                                )
                            }
                            if (verificationCode != null) {
                                Surface(
                                    color = Mint,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = posText(Res.string.pos_setup_confirm_6digit_code_title_en, Res.string.pos_setup_confirm_6digit_code_title_ar),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = OnMint,
                                        )
                                        Text(
                                            text = BilingualRtlFormatting.isolateCode(verificationCode),
                                            style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                                            color = PrimaryEmerald,
                                            textAlign = TextAlign.Center,
                                        )
                                        Text(
                                            text = posText(Res.string.pos_setup_verification_code_match_hint_en, Res.string.pos_setup_verification_code_match_hint_ar),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = OnMint,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                            }
                            Notice(deviceAdmissionStageText(selected.stage), caution = selected.stage in setOf(
                                LocalSetupDeviceAdmissionStage.ORIGINAL_UNAVAILABLE, LocalSetupDeviceAdmissionStage.TARGET_NOT_READY,
                                LocalSetupDeviceAdmissionStage.APPROVAL_UNRESOLVED, LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED), code = "POS-SET-009", screen = "setup.device.admission.screen")
                            selected.outcome?.let { outcome ->
                                Notice(
                                    deviceAdmissionOutcomeText(outcome),
                                    caution = outcome != LocalSetupDeviceAdmissionOutcome.APPLIED &&
                                        outcome != LocalSetupDeviceAdmissionOutcome.KNOWN_NO_EFFECT, code = "POS-SET-008", screen = "setup.device.admission.screen")
                            }
                            if (selected.requested != null && selected.requested?.sdkIdentity == null) {
                                Notice(posText(Res.string.pos_setup_this_original_has_no_sdk_bound_v2_id_en, Res.string.pos_setup_this_original_has_no_sdk_bound_v2_id_ar), caution = true, code = "POS-SET-007", screen = "setup.device.admission.screen")
                            }
                            when (selected.stage) {
                                LocalSetupDeviceAdmissionStage.HEAD_REVIEW -> if (selected.requested?.sdkIdentity != null && (view.quickOwnerCustodyAvailable || selected.headLogin != null)) {
                                    DeviceAdmissionHeadApproval(
                                        review = selected,
                                        enabled = enabled,
                                        useOneClickCustody = view.quickOwnerCustodyAvailable,
                                        approve = controller::approveDeviceAdmission,
                                        approveWithCustody = controller::approveDeviceAdmissionWithCustody,
                                    )
                                    if (canReturn) {
                                        PosSecondaryButton(
                                            text = posText(Res.string.pos_setup_reject_btn_en, Res.string.pos_setup_reject_btn_ar),
                                            onClick = controller::closeDeviceAdmissions,
                                            enabled = enabled,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                                LocalSetupDeviceAdmissionStage.APPROVED -> if (selected.requested?.sdkIdentity != null) {
                                    DeviceAdmissionConfirmation(selected, enabled, controller::admitApprovedDevice)
                                    if (canReturn) {
                                        PosSecondaryButton(
                                            text = posText(Res.string.pos_setup_reject_btn_en, Res.string.pos_setup_reject_btn_ar),
                                            onClick = controller::closeDeviceAdmissions,
                                            enabled = enabled,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                                else -> Unit
                            }
                            PosSecondaryButton(
                                text = posText(Res.string.pos_setup_read_look_up_only_this_original_en, Res.string.pos_setup_read_look_up_only_this_original_ar),
                                onClick = { controller.lookupDeviceAdmission(selected.reviewId) },
                                enabled = enabled,
                                glyph = Glyph.REFRESH,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                if (!canReturn) {
                    item {
                        Notice(posText(Res.string.pos_setup_uncertain_work_stays_on_its_original_en, Res.string.pos_setup_uncertain_work_stays_on_its_original_ar), info = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceAdmissionData(admission: LocalDeviceAdmission, title: String) {
    PosCard {
        CardHeading(title)
        ReviewField(posText(Res.string.pos_admin_device_id_en, Res.string.pos_admin_device_id_ar), admission.deviceId.value)
        ReviewField(posText(Res.string.pos_setup_admission_value_in_the_original_defi_en, Res.string.pos_setup_admission_value_in_the_original_defi_ar),
            if (admission.admitted) posText(Res.string.pos_admin_admitted_en, Res.string.pos_admin_admitted_ar) else posText(Res.string.pos_setup_not_admitted_en, Res.string.pos_setup_not_admitted_ar), code = false)
        ScopeDetails(admission.scope)
        ReviewField(posText(Res.string.pos_admin_admission_revision_en, Res.string.pos_admin_admission_revision_ar), admission.revision.value.toString())
        ReviewField(posText(Res.string.pos_setup_native_public_key_identifier_en, Res.string.pos_setup_native_public_key_identifier_ar), admission.publicKeyIdentifier ?: posText(Res.string.pos_admin_absent_en, Res.string.pos_admin_absent_ar))
        ReviewField(posText(Res.string.pos_setup_native_public_fingerprint_en, Res.string.pos_setup_native_public_fingerprint_ar), admission.publicFingerprint ?: posText(Res.string.pos_admin_absent_en, Res.string.pos_admin_absent_ar))
        val sortedCapabilities = remember(admission.capabilities) { admission.capabilities.sorted().joinToString("\n") }
        ReviewField(posText(Res.string.pos_setup_complete_capability_descriptions_not_en, Res.string.pos_setup_complete_capability_descriptions_not_ar),
            sortedCapabilities.ifEmpty { posText(Res.string.pos_admin_none_en, Res.string.pos_admin_none_ar) })
    }
}

@Composable
private fun DeviceAdmissionHeadApproval(
    review: LocalSetupDeviceAdmissionView,
    enabled: Boolean,
    useOneClickCustody: Boolean,
    approve: (DomainId, CharArray) -> Unit,
    approveWithCustody: (DomainId) -> Unit,
) {
    if (useOneClickCustody) {
        PosPrimaryButton(
            text = posText(Res.string.pos_setup_accept_device_btn_en, Res.string.pos_setup_accept_device_btn_ar),
            onClick = { approveWithCustody(review.reviewId) },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
        return
    }
    var secret by remember(review.reviewId) { mutableStateOf("") }
    var consent by remember(review.reviewId) { mutableStateOf(false) }
    DisposableEffect(review.reviewId, enabled) { onDispose { secret = ""; consent = false } }
    SetupSecret(secret, { secret = it; consent = false }, posText(Res.string.pos_admin_company_head_password_en, Res.string.pos_admin_company_head_password_ar), enabled, error = passwordError(secret))
    Consent(posText(Res.string.pos_setup_approve_this_device_for_the_selected_en, Res.string.pos_setup_approve_this_device_for_the_selected_ar),
        consent, enabled) { consent = it }
    PosPrimaryButton(
        text = posText(Res.string.pos_setup_approve_this_exact_original_only_en, Res.string.pos_setup_approve_this_exact_original_only_ar),
        onClick = {
            val head = secret.toCharArray()
            try { secret = ""; consent = false; approve(review.reviewId, head) }
            finally { head.fill('\u0000') }
        },
        enabled = enabled && consent && secret.length in 12..256,
        glyph = Glyph.CHECK,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun DeviceAdmissionConfirmation(review: LocalSetupDeviceAdmissionView, enabled: Boolean, admit: (DomainId) -> Unit) {
    var consent by remember(review.reviewId) { mutableStateOf(false) }
    DisposableEffect(review.reviewId, enabled) { onDispose { consent = false } }
    Consent(posText(Res.string.pos_setup_ask_the_same_original_native_master_en, Res.string.pos_setup_ask_the_same_original_native_master_ar), consent, enabled) { consent = it }
    PosPrimaryButton(
        text = posText(Res.string.pos_setup_admit_this_approved_original_device_en, Res.string.pos_setup_admit_this_approved_original_device_ar),
        onClick = { consent = false; admit(review.reviewId) },
        enabled = enabled && consent,
        glyph = Glyph.CHECK_CIRCLE,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun deviceAdmissionStageText(stage: LocalSetupDeviceAdmissionStage): String = when (stage) {
    LocalSetupDeviceAdmissionStage.ORIGINAL_UNAVAILABLE -> posText(Res.string.pos_setup_the_exact_native_original_cannot_cur_en, Res.string.pos_setup_the_exact_native_original_cannot_cur_ar)
    LocalSetupDeviceAdmissionStage.TARGET_NOT_READY -> posText(Res.string.pos_setup_this_original_is_not_eligible_for_ad_en, Res.string.pos_setup_this_original_is_not_eligible_for_ad_ar)
    LocalSetupDeviceAdmissionStage.HEAD_REVIEW -> posText(Res.string.pos_setup_the_complete_original_is_ready_for_e_en, Res.string.pos_setup_the_complete_original_is_ready_for_e_ar)
    LocalSetupDeviceAdmissionStage.APPROVAL_UNRESOLVED -> posText(Res.string.pos_setup_original_head_approval_is_unresolved_en, Res.string.pos_setup_original_head_approval_is_unresolved_ar)
    LocalSetupDeviceAdmissionStage.APPROVED -> posText(Res.string.pos_setup_exact_original_approval_data_is_reta_en, Res.string.pos_setup_exact_original_approval_data_is_reta_ar)
    LocalSetupDeviceAdmissionStage.ADMISSION_UNRESOLVED -> posText(Res.string.pos_setup_the_original_admission_outcome_is_un_en, Res.string.pos_setup_the_original_admission_outcome_is_un_ar)
    LocalSetupDeviceAdmissionStage.APPLIED -> posText(Res.string.pos_setup_the_actual_original_master_native_ou_en, Res.string.pos_setup_the_actual_original_master_native_ou_ar)
    LocalSetupDeviceAdmissionStage.KNOWN_NO_EFFECT -> posText(Res.string.pos_setup_actual_native_protected_original_loo_en, Res.string.pos_setup_actual_native_protected_original_loo_ar)
}

@Composable
private fun deviceAdmissionOutcomeText(outcome: LocalSetupDeviceAdmissionOutcome): String = when (outcome) {
    LocalSetupDeviceAdmissionOutcome.APPLIED -> posText(Res.string.pos_setup_original_admission_recorded_en, Res.string.pos_setup_original_admission_recorded_ar)
    LocalSetupDeviceAdmissionOutcome.KNOWN_NO_EFFECT -> posText(Res.string.pos_setup_original_settled_no_effect_result_ob_en, Res.string.pos_setup_original_settled_no_effect_result_ob_ar)
    LocalSetupDeviceAdmissionOutcome.DENIED -> posText(Res.string.pos_setup_the_original_operation_or_result_rea_en, Res.string.pos_setup_the_original_operation_or_result_rea_ar)
    LocalSetupDeviceAdmissionOutcome.UNAVAILABLE -> posText(Res.string.pos_setup_the_original_operation_or_result_rea_9fec35_en, Res.string.pos_setup_the_original_operation_or_result_rea_9fec35_ar)
    LocalSetupDeviceAdmissionOutcome.STORAGE_UNCERTAIN -> posText(Res.string.pos_setup_original_storage_or_outcome_is_uncer_en, Res.string.pos_setup_original_storage_or_outcome_is_uncer_ar)
    LocalSetupDeviceAdmissionOutcome.BUSY -> posText(Res.string.pos_setup_the_original_operation_or_lookup_is_en, Res.string.pos_setup_the_original_operation_or_lookup_is_ar)
}

@Composable
private fun deviceAdmissionNativePhaseText(phase: LocalDevicePairingPhase): String = when (phase) {
    LocalDevicePairingPhase.PREPARED -> posText(Res.string.pos_setup_original_target_prepared_no_target_p_en, Res.string.pos_setup_original_target_prepared_no_target_p_ar)
    LocalDevicePairingPhase.TARGET_PROVED -> posText(Res.string.pos_setup_original_target_possession_retained_en, Res.string.pos_setup_original_target_possession_retained_ar)
    LocalDevicePairingPhase.HEAD_CONSENT_INTENT -> posText(Res.string.pos_setup_original_head_consent_intent_retaine_en, Res.string.pos_setup_original_head_consent_intent_retaine_ar)
    LocalDevicePairingPhase.SIGNING_INTENT -> posText(Res.string.pos_setup_original_signing_unresolved_en, Res.string.pos_setup_original_signing_unresolved_ar)
    LocalDevicePairingPhase.APPROVED -> posText(Res.string.pos_setup_original_head_approval_data_retained_en, Res.string.pos_setup_original_head_approval_data_retained_ar)
    LocalDevicePairingPhase.UNSIGNED_RETIREMENT_SIGNING_INTENT -> posText(Res.string.pos_setup_original_unsigned_retirement_signing_en, Res.string.pos_setup_original_unsigned_retirement_signing_ar)
    LocalDevicePairingPhase.RETIRED_KNOWN_UNSIGNED -> posText(Res.string.pos_setup_known_unsigned_original_retired_not_en, Res.string.pos_setup_known_unsigned_original_retired_not_ar)
}

private fun deviceAdmissionPublicHex(bytes: ByteArray): String = try {
    val alphabet = "0123456789abcdef"
    buildString(bytes.size * 2) { bytes.forEach { byte ->
        val value = byte.toInt() and 255; append(alphabet[value ushr 4]); append(alphabet[value and 15])
    } }
} finally { bytes.fill(0) }

private fun computeAdmissionVerificationCode(
    selected: LocalSetupDeviceAdmissionView,
    view: LocalSetupView,
    activeCourier: LocalLanPairingCourierView?,
    courierMatchesSelected: Boolean,
): String? {
    if (courierMatchesSelected) {
        activeCourier?.matchCode?.takeIf { it.isNotBlank() }?.let { return it }
    }
    val invite = if (courierMatchesSelected) activeCourier?.invite else null
    val scope = invite?.scope
        ?: selected.requested?.request?.scope
        ?: view.native?.let { BranchScope(it.organizationId, it.companyId, it.branchId) }
        ?: return null
    val sessionTag = invite?.pairingToken ?: selected.originalActionId.value
    val materialDigestHex = selected.challengeDigest
        ?.takeIf { it.isNotBlank() }
        ?: selected.authorityDigest?.takeIf { it.isNotBlank() }
        ?: selected.requested?.target?.descriptorDigest?.value.orEmpty()
    return computePairingMatchCodeV1(
        scope = scope,
        sessionTag = sessionTag,
        deviceId = selected.deviceId,
        materialDigestHex = materialDigestHex,
    )
}
