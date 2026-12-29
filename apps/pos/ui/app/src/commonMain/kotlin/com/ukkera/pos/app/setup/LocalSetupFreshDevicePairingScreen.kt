package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.CanvasBg
import com.ukkera.pos.app.ui.CardHeading
import com.ukkera.pos.app.ui.ExpandableDetailsSection
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.Notice
import com.ukkera.pos.app.ui.Outline
import com.ukkera.pos.app.ui.PosCard
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.app.ui.PrimaryEmerald
import com.ukkera.pos.app.ui.ReviewField
import com.ukkera.pos.app.ui.ScopeDetails
import com.ukkera.pos.app.ui.SectionHeading
import com.ukkera.pos.app.ui.StatusPill
import com.ukkera.pos.app.ui.TextPrimary
import com.ukkera.pos.app.ui.touchTarget
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText

/** Full public transfer review and separate explicit ceremonies, without automatic admission. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun LocalSetupFreshDevicePairingScreen(controller: LocalSetupController, view: LocalSetupView,
    language: AppLanguage, onLanguageChange: (AppLanguage) -> Unit, modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null, lanPermissionGranted: Boolean = true,
    onRequestLanPermission: (() -> Unit)? = null, lockOnBack: Boolean = true) {
    val profile = controller.compositionProfile
    val selected = view.freshDevicePairing
    val isMaster = selected?.role == LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER
    val retiredChallenge = selected?.retirement?.originalChallenge
    val showRetiredChallenge = retiredChallenge != null && retiredChallenge.challengeDigest != selected?.challenge?.challengeDigest
    val lanClientOwnsTarget = view.lan.role == LocalSetupLanRole.CLIENT && view.lan.status != LocalSetupLanStatus.NOT_ATTACHED
    val enabled = !view.locked && view.work == null && view.problem != LocalSetupProblem.CLOSE_UNCONFIRMED && !lanClientOwnsTarget
    val listState = rememberLazyListState()
    var requestedChallenge by remember { mutableStateOf<DomainId?>(null) }
    val readyChallenge = selected?.takeIf { isMaster && enabled &&
        it.stage == LocalSetupFreshDevicePairingStage.MASTER_CHALLENGE_READY }?.originalRequestId
    val completedMasterExport = selected?.document?.takeIf { isMaster && enabled &&
        it.outcome == LocalSetupPairingDocumentOutcome.EXPORTED &&
        (it.kind == LocalSetupPairingDocumentKind.CHALLENGE || it.kind == LocalSetupPairingDocumentKind.APPROVED_MASTER) }
    LaunchedEffect(readyChallenge, requestedChallenge, completedMasterExport) {
        if (completedMasterExport != null || readyChallenge != null && readyChallenge == requestedChallenge) {
            // The header and identity are one item before the Master exchange.
            listState.scrollToItem(1)
            requestedChallenge = null
        }
    }
    CompositionLocalProvider(LocalAppLanguage provides language, LocalLayoutDirection provides language.direction) {
        PosTheme {
            Surface(modifier.fillMaxSize(), color = CanvasBg) {
                Column(Modifier.fillMaxSize()) {
                    val canCloseToSetup = lockOnBack && enabled && selected != null &&
                        selected.readmission == null && selected.retirement == null &&
                        (selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET ||
                            (selected.role == LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER && freshMasterMayLeaveOriginal(selected)))
                    SetupToolbar(
                        controller = controller,
                        language = language,
                        change = onLanguageChange,
                        back = if (canCloseToSetup) controller::closeFreshDevicePairing else onBack,
                        title = posText(Res.string.pos_setup_pair_device_en, Res.string.pos_setup_pair_device_ar),
                        lockOnBack = if (canCloseToSetup) false else lockOnBack,
                    )
                    Box(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
                    LazyColumn(
                        Modifier.widthIn(max = 860.dp).fillMaxSize().padding(horizontal = 20.dp, vertical = 20.dp),
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                LocalSetupCompositionNotice(controller)
                                SectionHeading(
                                    posText(Res.string.pos_setup_pair_a_new_physical_device_en, Res.string.pos_setup_pair_a_new_physical_device_ar),
                                    posText(Res.string.pos_setup_exchange_device_identity_challenge_a_en, Res.string.pos_setup_exchange_device_identity_challenge_a_ar),
                                )
                                view.work?.let {
                                    PosCard(subtle = true) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(22.dp),
                                                strokeWidth = 2.5.dp,
                                                color = PrimaryEmerald,
                                            )
                                            Text(
                                                workText(it),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = TextPrimary,
                                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                            )
                                        }
                                    }
                                }
                                view.problem?.let {
                                    Notice(
                                        problemText(it),
                                        caution = true,
                                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, code = "POS-PAIR-013", screen = "setup.fresh.device.pairing.screen")
                                }
                                view.nativeProblem?.let { Notice(problemText(it), caution = true, code = "POS-PAIR-012", screen = "setup.fresh.device.pairing.screen") }
                                ExpandableDetailsSection(posText(Res.string.pos_setup_advanced_network_settings_en, Res.string.pos_setup_advanced_network_settings_ar)) {
                                    LocalSetupLanSection(controller, view, lanPermissionGranted, onRequestLanPermission)
                                }
                                if (lanClientOwnsTarget || selected?.verifiedMaster != null && selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET) {
                                    OutlinedButton(
                                        onClick = controller::openRetainedClientReadmission,
                                        enabled = !view.locked && view.work == null && view.problem != LocalSetupProblem.CLOSE_UNCONFIRMED,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth().touchTarget(),
                                    ) {
                                        Text(posText(Res.string.pos_setup_restore_this_client_s_withdrawn_acce_en, Res.string.pos_setup_restore_this_client_s_withdrawn_acce_ar))
                                    }
                                }
                                if (lanClientOwnsTarget) {
                                    Notice(
                                        posText(Res.string.pos_setup_the_retained_lan_client_owns_this_ta_en, Res.string.pos_setup_the_retained_lan_client_owns_this_ta_ar),
                                        caution = true, code = "POS-PAIR-011", screen = "setup.fresh.device.pairing.screen")
                                }
                                if (selected == null && !lanClientOwnsTarget) {
                                    PosCard {
                                        Notice(
                                            posText(Res.string.pos_setup_the_original_pairing_context_is_unav_en, Res.string.pos_setup_the_original_pairing_context_is_unav_ar),
                                            caution = true, code = "POS-PAIR-010", screen = "setup.fresh.device.pairing.screen")
                                        OutlinedButton(
                                            onClick = controller::openFreshDevicePairing,
                                            enabled = enabled,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth().touchTarget(),
                                        ) { Text(posText(Res.string.pos_setup_read_original_pairing_context_en, Res.string.pos_setup_read_original_pairing_context_ar)) }
                                    }
                                } else if (selected != null) {
                                    PosCard {
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            CardHeading(
                                                posText(Res.string.pos_setup_pairing_session_en, Res.string.pos_setup_pairing_session_ar),
                                                if (selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET) {
                                                    posText(Res.string.pos_setup_new_physical_target_en, Res.string.pos_setup_new_physical_target_ar)
                                                } else {
                                                    posText(Res.string.pos_setup_original_operational_branch_master_en, Res.string.pos_setup_original_operational_branch_master_ar)
                                                },
                                                modifier = Modifier.weight(1f),
                                            )
                                            StatusPill(
                                                text = if (isMaster) posText(Res.string.pos_setup_master_en, Res.string.pos_setup_master_ar) else posText(Res.string.pos_setup_new_device_en, Res.string.pos_setup_new_device_ar),
                                                info = !isMaster,
                                            )
                                        }
                                        selected.readmission?.let { selection ->
                                            HorizontalDivider(color = Outline)
                                            CardHeading(posText(Res.string.pos_setup_explicit_device_readmission_en, Res.string.pos_setup_explicit_device_readmission_ar))
                                            ReviewField(posText(Res.string.pos_setup_withdrawn_device_en, Res.string.pos_setup_withdrawn_device_ar), selection.retiredDeviceId.value)
                                            ReviewField(posText(Res.string.pos_setup_requested_mode_en, Res.string.pos_setup_requested_mode_ar), selection.mode.name)
                                            Notice(
                                                posText(Res.string.pos_setup_import_the_same_original_identity_to_en, Res.string.pos_setup_import_the_same_original_identity_to_ar),
                                            )
                                        }
                                        if (!isMaster) Notice(freshPairingStageText(selected.stage), caution = selected.stage in FRESH_PAIRING_UNRESOLVED_STAGES, code = "POS-PAIR-009", screen = "setup.fresh.device.pairing.screen")
                                        selected.nativePhase?.let {
                                            ReviewField(
                                                posText(Res.string.pos_setup_native_original_master_phase_en, Res.string.pos_setup_native_original_master_phase_ar),
                                                freshMasterNativePhaseText(it),
                                                code = false,
                                            )
                                        }
                                        if (selected.originalIntentId != null || selected.originalRequestId != null ||
                                            (selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET &&
                                                (selected.responseCycle > 0 || selected.retirement != null || selected.continuationAttempted))
                                        ) {
                                            ExpandableDetailsSection(
                                                title = posText(Res.string.pos_setup_retained_pairing_identifiers_en, Res.string.pos_setup_retained_pairing_identifiers_ar),
                                            ) {
                                                selected.originalIntentId?.let { ReviewField(posText(Res.string.pos_setup_retained_local_target_intent_en, Res.string.pos_setup_retained_local_target_intent_ar), it.value) }
                                                selected.originalRequestId?.let { ReviewField(posText(Res.string.pos_setup_exact_original_master_request_en, Res.string.pos_setup_exact_original_master_request_ar), it.value) }
                                                if (selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET &&
                                                    (selected.responseCycle > 0 || selected.retirement != null || selected.continuationAttempted)
                                                ) {
                                                    ReviewField(
                                                        posText(Res.string.pos_setup_retained_response_cycle_0_is_initial_en, Res.string.pos_setup_retained_response_cycle_0_is_initial_ar),
                                                        selected.responseCycle.toString(),
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET) {
                                        FastClientLanPairingCard(
                                            controller = controller,
                                            selected = selected,
                                            enabled = enabled,
                                        )
                                    }
                                    if (selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET && selected.stage == LocalSetupFreshDevicePairingStage.TARGET_INPUT) {
                                        PosCard {
                                            FreshTargetInputs(enabled, profile, selected.lanCourier.invite?.scope, controller::reviewFreshDeviceTarget)
                                        }
                                    }
                                    selected.targetInput?.let { input ->
                                        PosCard {
                                            CardHeading(posText(Res.string.pos_setup_exact_local_target_request_en, Res.string.pos_setup_exact_local_target_request_ar))
                                            ReviewField(posText(Res.string.pos_setup_private_local_acquisition_name_en, Res.string.pos_setup_private_local_acquisition_name_ar), input.deviceName, code = false)
                                            ReviewField(posText(Res.string.pos_setup_sdk_appid_en, Res.string.pos_setup_sdk_appid_ar), input.appId)
                                            if (profile == null || !input.matchesRpcNamespace(profile)) {
                                                Notice(
                                                    posText(Res.string.pos_setup_this_retained_appid_is_not_the_branc_en, Res.string.pos_setup_this_retained_appid_is_not_the_branc_ar),
                                                    caution = true, code = "POS-PAIR-008", screen = "setup.fresh.device.pairing.screen")
                                            }
                                            ExpandableDetailsSection(
                                                title = posText(Res.string.pos_setup_target_scope_capabilities_en, Res.string.pos_setup_target_scope_capabilities_ar),
                                            ) {
                                                ScopeDetails(input.scope)
                                                ReviewField(posText(Res.string.pos_setup_requested_capability_descriptions_en, Res.string.pos_setup_requested_capability_descriptions_ar), capabilitiesText(input.capabilities))
                                                Notice(
                                                    posText(Res.string.pos_setup_the_name_is_retained_only_on_this_ta_en, Res.string.pos_setup_the_name_is_retained_only_on_this_ta_ar),
                                                )
                                            }
                                        }
                                    }
                                    if (selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET && selected.preparationAttempted && selected.targetInput == null) {
                                        Notice(
                                            posText(Res.string.pos_setup_the_original_private_acquisition_nam_en, Res.string.pos_setup_the_original_private_acquisition_nam_ar),
                                            caution = true, code = "POS-PAIR-007", screen = "setup.fresh.device.pairing.screen")
                                    }
                                    selected.targetReference?.let { original ->
                                        PosCard {
                                            CardHeading(posText(Res.string.pos_setup_actual_retained_target_reference_en, Res.string.pos_setup_actual_retained_target_reference_ar))
                                            ReviewField(
                                                posText(Res.string.pos_setup_native_target_phase_en, Res.string.pos_setup_native_target_phase_ar),
                                                freshTargetNativePhaseText(original.phase),
                                                code = false,
                                            )
                                            ReviewField(posText(Res.string.pos_setup_target_device_en, Res.string.pos_setup_target_device_ar), original.deviceId.value)
                                            ExpandableDetailsSection(
                                                title = posText(Res.string.pos_setup_technical_target_digests_keys_en, Res.string.pos_setup_technical_target_digests_keys_ar),
                                            ) {
                                                ReviewField(posText(Res.string.pos_setup_native_preparation_en, Res.string.pos_setup_native_preparation_ar), original.originalPreparationId.value)
                                                ReviewField(posText(Res.string.pos_setup_native_key_id_en, Res.string.pos_setup_native_key_id_ar), original.keyId.value)
                                                original.originalResponseId?.let { ReviewField(posText(Res.string.pos_setup_original_private_response_reference_en, Res.string.pos_setup_original_private_response_reference_ar), it.value) }
                                                original.originalPairingActionId?.let { ReviewField(posText(Res.string.pos_setup_original_pairing_action_en, Res.string.pos_setup_original_pairing_action_ar), it.value) }
                                                original.challengeDigest?.let { ReviewField(posText(Res.string.pos_setup_original_challenge_digest_en, Res.string.pos_setup_original_challenge_digest_ar), it.value) }
                                                original.originalSdkAcquisitionId?.let { ReviewField(posText(Res.string.pos_setup_original_sdk_acquisition_en, Res.string.pos_setup_original_sdk_acquisition_ar), it.value) }
                                                original.sdkIdentityDigest?.let { ReviewField(posText(Res.string.pos_setup_original_identity_digest_en, Res.string.pos_setup_original_identity_digest_ar), it.value) }
                                            }
                                        }
                                    }
                                    selected.identity?.let {
                                        FreshIdentityDetails(it)
                                        if (it.appId != profile?.appId(it.target.admission.scope)) {
                                            Notice(
                                                posText(Res.string.pos_setup_this_historical_sdk_identity_is_not_en, Res.string.pos_setup_this_historical_sdk_identity_is_not_ar),
                                                caution = true, code = "POS-PAIR-006", screen = "setup.fresh.device.pairing.screen")
                                        }
                                    }
                                }
                            }
                        }
                        if (selected != null && isMaster) {
                            // Keep the reviewed identity above this item. Preparation and its native
                            // result share one scroll anchor, before the newly published proof details.
                            item(key = "original-master-document-exchange") {
                                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                    FastMasterLanPairingCard(
                                        controller = controller,
                                        view = view,
                                        selected = selected,
                                        enabled = enabled,
                                    )
                                    PosCard {
                                        Notice(
                                            freshPairingStageText(selected.stage),
                                            caution = selected.stage in FRESH_PAIRING_UNRESOLVED_STAGES,
                                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, code = "POS-PAIR-005", screen = "setup.fresh.device.pairing.screen")
                                        selected.document?.let { FreshPairingDocumentStatus(it) }
                                        FreshMasterDocumentActions(controller, selected, enabled, profile) {
                                            requestedChallenge = selected.originalRequestId
                                            controller.prepareFreshDeviceChallenge(selected.reviewId)
                                        }
                                    }
                                }
                            }
                        }
                        if (selected != null && (selected.challenge != null || selected.masterTransfer != null || selected.verifiedMaster != null)) {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                    selected.challenge?.let { FreshChallengeDetails(it) }
                                    selected.masterTransfer?.let { transfer ->
                                        PosCard {
                                            CardHeading(posText(Res.string.pos_setup_original_master_approval_root_transf_en, Res.string.pos_setup_original_master_approval_root_transf_ar))
                                            ReviewField(posText(Res.string.pos_setup_complete_transfer_digest_en, Res.string.pos_setup_complete_transfer_digest_ar), transfer.transferDigest.value)
                                            Notice(
                                                posText(Res.string.pos_setup_this_imported_document_is_review_dat_en, Res.string.pos_setup_this_imported_document_is_review_dat_ar),
                                                caution = true, code = "POS-PAIR-004", screen = "setup.fresh.device.pairing.screen")
                                        }
                                    }
                                    selected.verifiedMaster?.let { master ->
                                        PosCard {
                                            StatusPill(posText(Res.string.pos_setup_verified_master_en, Res.string.pos_setup_verified_master_ar))
                                            CardHeading(posText(Res.string.pos_setup_native_verified_original_master_sele_en, Res.string.pos_setup_native_verified_original_master_sele_ar))
                                            ReviewField(posText(Res.string.pos_setup_original_master_name_en, Res.string.pos_setup_original_master_name_ar), master.exactDeviceName, code = false)
                                            ReviewField(posText(Res.string.pos_setup_original_master_fingerprint_en, Res.string.pos_setup_original_master_fingerprint_ar), master.fingerprint.value)
                                            Notice(
                                                posText(Res.string.pos_setup_the_target_s_native_readback_verifie_en, Res.string.pos_setup_the_target_s_native_readback_verifie_ar),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        items(selected?.challenge?.requested?.retainedAdmissions.orEmpty(), key = { "census-${it.deviceId.value}" }) { admission ->
                            FreshAdmissionDetails(admission, posText(Res.string.pos_setup_retained_admission_in_the_complete_o_en, Res.string.pos_setup_retained_admission_in_the_complete_o_ar))
                        }
                        if (selected != null) {
                            selected.retirement?.let { retirement ->
                                item {
                                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                        FreshRetirementDetails(retirement)
                                        if (showRetiredChallenge) FreshChallengeDetails(checkNotNull(retiredChallenge))
                                        else Notice(
                                            posText(Res.string.pos_setup_the_complete_challenge_and_retained_en, Res.string.pos_setup_the_complete_challenge_and_retained_ar),
                                        )
                                    }
                                }
                                if (showRetiredChallenge) {
                                    items(
                                        checkNotNull(retiredChallenge).requested.retainedAdmissions,
                                        key = { "retired-census-${it.deviceId.value}" },
                                    ) { admission ->
                                        FreshAdmissionDetails(admission, posText(Res.string.pos_setup_retained_admission_in_r_s_complete_o_en, Res.string.pos_setup_retained_admission_in_r_s_complete_o_ar))
                                    }
                                }
                            }
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                    selected.possession?.let { possession ->
                                        PosCard {
                                            CardHeading(posText(Res.string.pos_setup_exact_original_possession_response_en, Res.string.pos_setup_exact_original_possession_response_ar))
                                            ReviewField(posText(Res.string.pos_setup_target_device_en, Res.string.pos_setup_target_device_ar), possession.deviceId.value)
                                            ExpandableDetailsSection(
                                                title = posText(Res.string.pos_setup_possession_proof_signature_digests_en, Res.string.pos_setup_possession_proof_signature_digests_ar),
                                            ) {
                                                ReviewField(posText(Res.string.pos_setup_original_action_en, Res.string.pos_setup_original_action_ar), possession.originalActionId.value)
                                                ReviewField(posText(Res.string.pos_setup_original_challenge_digest_en, Res.string.pos_setup_original_challenge_digest_ar), possession.challengeDigest.value)
                                                ReviewField(posText(Res.string.pos_setup_native_key_id_en, Res.string.pos_setup_native_key_id_ar), possession.keyId.value)
                                                ReviewField(posText(Res.string.pos_setup_native_descriptor_digest_en, Res.string.pos_setup_native_descriptor_digest_ar), possession.descriptorDigest.value)
                                                possession.sdkIdentityDigest?.let { ReviewField(posText(Res.string.pos_setup_sdk_identity_digest_en, Res.string.pos_setup_sdk_identity_digest_ar), it.value) }
                                                ReviewField(posText(Res.string.pos_setup_original_public_possession_signature_en, Res.string.pos_setup_original_public_possession_signature_ar), freshPublicHex(possession.copySignature()))
                                            }
                                            Notice(
                                                posText(Res.string.pos_setup_a_transferred_signature_is_public_da_en, Res.string.pos_setup_a_transferred_signature_is_public_da_ar),
                                            )
                                        }
                                    }
                                    PosCard {
                                        if (!isMaster) selected.document?.let { FreshPairingDocumentStatus(it) }
                                        FreshPairingActions(controller, selected, enabled, profile)
                                        HorizontalDivider(color = Outline)
                                        OutlinedButton(
                                            onClick = { controller.recoverFreshDevicePairing(selected.reviewId) },
                                            enabled = enabled,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth().touchTarget(),
                                        ) { Text(posText(Res.string.pos_setup_read_recover_only_this_original_en, Res.string.pos_setup_read_recover_only_this_original_ar)) }
                                        OutlinedButton(
                                            onClick = controller::closeFreshDevicePairing,
                                            enabled = enabled &&
                                                (selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET || freshMasterMayLeaveOriginal(selected)),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth().touchTarget(),
                                        ) { Text(posText(Res.string.pos_setup_retain_original_history_and_return_en, Res.string.pos_setup_retain_original_history_and_return_ar)) }
                                        ExpandableDetailsSection(
                                            title = posText(Res.string.pos_setup_transfer_size_recovery_limits_en, Res.string.pos_setup_transfer_size_recovery_limits_ar),
                                        ) {
                                            Notice(
                                                posText(Res.string.pos_setup_transfer_the_complete_binary_documen_en, Res.string.pos_setup_transfer_the_complete_binary_documen_ar),
                                            )
                                            Notice(
                                                posText(Res.string.pos_setup_lost_or_uncertain_replies_remain_ori_en, Res.string.pos_setup_lost_or_uncertain_replies_remain_ori_ar),
                                            )
                                        }
                                    }
                                }
                            }
                            if (selected.role == LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER) {
                                items(selected.masterOriginals, key = { "request-${it.originalRequestId.value}" }) { original ->
                                    PosCard {
                                        ReviewField(posText(Res.string.pos_setup_retained_original_master_request_en, Res.string.pos_setup_retained_original_master_request_ar), original.originalRequestId.value)
                                        original.originalActionId?.let { ReviewField(posText(Res.string.pos_setup_retained_original_action_en, Res.string.pos_setup_retained_original_action_ar), it.value) }
                                        ReviewField(posText(Res.string.pos_setup_exact_requested_target_device_en, Res.string.pos_setup_exact_requested_target_device_ar), original.deviceId.value)
                                        ReviewField(posText(Res.string.pos_setup_exact_native_key_en, Res.string.pos_setup_exact_native_key_ar), original.keyId.value)
                                        OutlinedButton(
                                            onClick = { controller.inspectFreshDevicePairing(original.originalRequestId) },
                                            enabled = enabled && (selected.blockedRequestId == null || selected.blockedRequestId == original.originalRequestId),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth().touchTarget(),
                                        ) { Text(posText(Res.string.pos_setup_review_this_exact_saved_request_en, Res.string.pos_setup_review_this_exact_saved_request_ar)) }
                                    }
                                }
                                item {
                                    PosCard {
                                        selected.blockedRequestId?.let {
                                            ReviewField(posText(Res.string.pos_setup_original_requiring_recovery_before_n_en, Res.string.pos_setup_original_requiring_recovery_before_n_ar), it.value)
                                        }
                                        if (freshMasterUnsignedRetired(selected)) {
                                            Notice(
                                                posText(Res.string.pos_setup_the_actual_original_master_confirmed_en, Res.string.pos_setup_the_actual_original_master_confirmed_ar),
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = controller::beginFreshDevicePairing,
                                            enabled = enabled && selected.blockedRequestId == null && freshMasterMayLeaveOriginal(selected),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth().touchTarget(),
                                        ) {
                                            Text(
                                                if (freshMasterUnsignedRetired(selected)) {
                                                    posText(Res.string.pos_setup_review_a_separate_successor_request_en, Res.string.pos_setup_review_a_separate_successor_request_ar)
                                                } else {
                                                    posText(Res.string.pos_setup_review_a_separately_requested_new_de_en, Res.string.pos_setup_review_a_separately_requested_new_de_ar)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    }
                }
            }
        }
    }
}
