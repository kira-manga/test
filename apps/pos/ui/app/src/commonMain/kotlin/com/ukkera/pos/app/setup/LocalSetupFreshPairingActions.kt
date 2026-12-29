package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.ui.BilingualRtlFormatting
import com.ukkera.pos.app.ui.CardHeading
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.Notice
import com.ukkera.pos.app.ui.PosCard
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.PosTestTags
import com.ukkera.pos.app.ui.ReviewField
import com.ukkera.pos.app.ui.touchTarget
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalCompositionSdkProfileV1
import com.ukkera.pos.security.LocalDevicePairingPhase
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText

@Composable
internal fun FreshTargetInputs(
    enabled: Boolean,
    profile: LocalCompositionSdkProfileV1?,
    inviteScope: BranchScope?,
    review: (LocalSetupFreshDeviceTargetInput) -> Unit,
) {
    var organization by remember { mutableStateOf(inviteScope?.organizationId?.value.orEmpty()) }
    var company by remember { mutableStateOf(inviteScope?.companyId?.value.orEmpty()) }
    var branch by remember { mutableStateOf(inviteScope?.branchId?.value.orEmpty()) }
    LaunchedEffect(inviteScope) {
        if (inviteScope != null) {
            organization = inviteScope.organizationId.value
            company = inviteScope.companyId.value
            branch = inviteScope.branchId.value
        }
    }
    var name by remember { mutableStateOf("") }
    var capabilities by remember { mutableStateOf("") }
    val scope = remember(organization, company, branch) {
        runCatching {
            BranchScope(DomainId(organization), DomainId(company), DomainId(branch)).also {
                require(listOf(it.organizationId, it.companyId, it.branchId).distinct().size == 3)
            }
        }.getOrNull()
    }
    val appId = scope?.let { profile?.appId(it)?.value }
    val input = remember(scope, appId, name, capabilities) {
        runCatching {
            val codes = if (capabilities.isEmpty()) emptyList() else capabilities.split('\n')
            require(codes.none { it.isEmpty() } && codes.distinct().size == codes.size)
            LocalSetupFreshDeviceTargetInput(requireNotNull(scope), codes.toSet(), requireNotNull(appId), name.trim())
        }.getOrNull()
    }
    CardHeading(posText(Res.string.pos_setup_review_a_distinct_new_target_en, Res.string.pos_setup_review_a_distinct_new_target_ar))
    Notice(
        posText(Res.string.pos_setup_enter_the_branch_s_exact_organizatio_en, Res.string.pos_setup_enter_the_branch_s_exact_organizatio_ar),
    )
    FreshInput(organization, { organization = it }, posText(Res.string.pos_setup_organization_uuid_en, Res.string.pos_setup_organization_uuid_ar), enabled)
    FreshInput(company, { company = it }, posText(Res.string.pos_setup_company_uuid_en, Res.string.pos_setup_company_uuid_ar), enabled)
    FreshInput(branch, { branch = it }, posText(Res.string.pos_setup_branch_uuid_en, Res.string.pos_setup_branch_uuid_ar), enabled)
    if (appId != null) ReviewField(posText(Res.string.pos_setup_branch_sdk_appid_derived_en, Res.string.pos_setup_branch_sdk_appid_derived_ar), appId)
    else Notice(
        posText(Res.string.pos_setup_enter_three_distinct_canonical_branc_en, Res.string.pos_setup_enter_three_distinct_canonical_branc_ar),
    )
    FreshInput(name, { name = it }, posText(Res.string.pos_setup_private_local_device_name_en, Res.string.pos_setup_private_local_device_name_ar), enabled)
    OutlinedTextField(
        value = capabilities,
        onValueChange = { capabilities = it },
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        label = { Text(posText(Res.string.pos_setup_capability_codes_one_exact_code_per_en, Res.string.pos_setup_capability_codes_one_exact_code_per_ar)) },
        modifier = Modifier.fillMaxWidth(),
        minLines = 3,
        maxLines = 8,
    )
    Notice(
        posText(Res.string.pos_setup_use_up_to_64_distinct_case_sensitive_en, Res.string.pos_setup_use_up_to_64_distinct_case_sensitive_ar),
    )
    PosPrimaryButton(
        text = posText(Res.string.pos_setup_review_these_exact_target_inputs_en, Res.string.pos_setup_review_these_exact_target_inputs_ar),
        onClick = { input?.let(review) },
        enabled = enabled && input != null,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun FreshInput(value: String, change: (String) -> Unit, label: String, enabled: Boolean) {
    OutlinedTextField(
        value = value,
        onValueChange = change,
        label = { Text(label) },
        enabled = enabled,
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun FreshPairingActions(controller: LocalSetupController, selected: LocalSetupFreshDevicePairingView, enabled: Boolean, profile: LocalCompositionSdkProfileV1?) {
    val reviewId = selected.reviewId
    val namespaceCompatible = selected.identity?.let {
        it.appId == profile?.appId(it.target.admission.scope)
    } == true
    when (selected.stage) {
        LocalSetupFreshDevicePairingStage.TARGET_INPUT_REVIEW -> FreshExplicitAction(reviewId, enabled,
            posText(Res.string.pos_setup_i_reviewed_the_exact_branch_capabili_en, Res.string.pos_setup_i_reviewed_the_exact_branch_capabili_ar),
            posText(Res.string.pos_setup_retain_intent_and_prepare_this_new_t_en, Res.string.pos_setup_retain_intent_and_prepare_this_new_t_ar)) { controller.prepareFreshDeviceTarget(reviewId) }
        LocalSetupFreshDevicePairingStage.TARGET_KEY_READY -> if (selected.targetInput != null) FreshExplicitAction(reviewId,
            enabled && profile != null && selected.targetInput.matchesRpcNamespace(profile),
            posText(Res.string.pos_setup_acquire_only_this_target_s_actual_or_en, Res.string.pos_setup_acquire_only_this_target_s_actual_or_ar),
            posText(Res.string.pos_setup_retain_intent_and_acquire_original_s_en, Res.string.pos_setup_retain_intent_and_acquire_original_s_ar)) { controller.acquireFreshDeviceSdkIdentity(reviewId) }
        LocalSetupFreshDevicePairingStage.TARGET_CHALLENGE_REVIEW -> FreshExplicitAction(reviewId, enabled && namespaceCompatible,
            posText(Res.string.pos_setup_i_reviewed_the_complete_original_mas_en, Res.string.pos_setup_i_reviewed_the_complete_original_mas_ar),
            posText(Res.string.pos_setup_retain_exact_signing_intent_and_resp_en, Res.string.pos_setup_retain_exact_signing_intent_and_resp_ar)) { controller.respondFreshDeviceChallenge(reviewId) }
        LocalSetupFreshDevicePairingStage.MASTER_POSSESSION_REVIEW -> FreshExplicitAction(reviewId, enabled && namespaceCompatible,
            posText(Res.string.pos_setup_i_reviewed_the_exact_response_agains_en, Res.string.pos_setup_i_reviewed_the_exact_response_agains_ar),
            posText(Res.string.pos_setup_verify_this_original_target_proof_on_en, Res.string.pos_setup_verify_this_original_target_proof_on_ar)) { controller.proveFreshDeviceTarget(reviewId) }
        LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIREMENT_REVIEW -> if (freshMasterMayReviewUnsignedRetirement(selected))
            FreshExplicitAction(reviewId, enabled,
                posText(Res.string.pos_setup_i_reviewed_this_complete_original_ch_en, Res.string.pos_setup_i_reviewed_this_complete_original_ch_ar),
                posText(Res.string.pos_setup_retain_exact_intent_and_retire_this_en, Res.string.pos_setup_retain_exact_intent_and_retire_this_ar)) { controller.retireUnsignedDevicePairing(reviewId) }
        LocalSetupFreshDevicePairingStage.TARGET_RETIREMENT_REVIEW -> if (selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET &&
            selected.identity != null && selected.retirement != null && !selected.continuationAttempted)
            FreshExplicitAction(reviewId, enabled && namespaceCompatible,
                posText(Res.string.pos_setup_i_reviewed_r_as_data_and_its_complet_en, Res.string.pos_setup_i_reviewed_r_as_data_and_its_complet_ar),
                posText(Res.string.pos_setup_retain_exact_intent_and_allocate_one_en, Res.string.pos_setup_retain_exact_intent_and_allocate_one_ar)) { controller.continueUnsignedDevicePairing(reviewId) }
        LocalSetupFreshDevicePairingStage.TARGET_PROVED, LocalSetupFreshDevicePairingStage.RETAINED_ADMISSION_HANDOFF ->
            OutlinedButton(onClick = { controller.handoffFreshDeviceAdmission(reviewId) }, enabled = enabled && !selected.retirementAttempted && selected.retirement == null,
                modifier = Modifier.fillMaxWidth().touchTarget()) { Text(posText(Res.string.pos_setup_open_separate_head_admission_review_en, Res.string.pos_setup_open_separate_head_admission_review_ar)) }
        LocalSetupFreshDevicePairingStage.TARGET_MASTER_REVIEW -> FreshExplicitAction(reviewId, enabled,
            posText(Res.string.pos_setup_i_reviewed_this_exact_original_maste_en, Res.string.pos_setup_i_reviewed_this_exact_original_maste_ar),
            posText(Res.string.pos_setup_verify_and_retain_this_original_mast_en, Res.string.pos_setup_verify_and_retain_this_original_mast_ar)) { controller.verifyApprovedPairingMaster(reviewId) }
        else -> Unit
    }
    if (freshMasterMayReviewUnsignedRetirement(selected) && selected.stage != LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIREMENT_REVIEW) {
        OutlinedButton(onClick = { controller.reviewUnsignedDevicePairingRetirement(reviewId) }, enabled = enabled,
            modifier = Modifier.fillMaxWidth().touchTarget()) { Text(posText(Res.string.pos_setup_review_retirement_of_this_known_unsi_en, Res.string.pos_setup_review_retirement_of_this_known_unsi_ar)) }
    }
    if (freshMasterUnsignedRetired(selected)) {
        OutlinedButton(onClick = { controller.exportFreshDeviceDocument(reviewId, LocalSetupPairingDocumentKind.UNSIGNED_RETIREMENT) }, enabled = enabled,
            modifier = Modifier.fillMaxWidth().touchTarget()) { Text(posText(Res.string.pos_setup_re_read_and_export_exact_native_reti_en, Res.string.pos_setup_re_read_and_export_exact_native_reti_ar)) }
    }
    if (selected.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET && selected.identity != null) {
        val lanActive = selected.lanCourier.invite != null
        var showOfflineFiles by remember(reviewId, lanActive) { mutableStateOf(!lanActive) }
        if (lanActive) {
            CardHeading(posText(Res.string.pos_setup_direct_over_lan_exchange_no_bin_file_en, Res.string.pos_setup_direct_over_lan_exchange_no_bin_file_ar))
            PosPrimaryButton(
                text = posText(Res.string.pos_setup_s_1_send_device_identity_to_master_o_en, Res.string.pos_setup_s_1_send_device_identity_to_master_o_ar),
                onClick = { controller.sendFreshDeviceIdentityOverLan(reviewId) },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            )
            PosPrimaryButton(
                text = posText(Res.string.pos_setup_s_2_fetch_challenge_from_master_over_en, Res.string.pos_setup_s_2_fetch_challenge_from_master_over_ar),
                onClick = { controller.fetchFreshDeviceChallengeFromLan(reviewId) },
                enabled = enabled && !selected.continuationAttempted &&
                    selected.stage !in setOf(LocalSetupFreshDevicePairingStage.TARGET_RETIREMENT_REVIEW, LocalSetupFreshDevicePairingStage.TARGET_CONTINUATION_UNRESOLVED),
                modifier = Modifier.fillMaxWidth(),
            )
            if (selected.possession != null) {
                PosPrimaryButton(
                    text = posText(Res.string.pos_setup_s_3_send_signed_proof_to_master_over_en, Res.string.pos_setup_s_3_send_signed_proof_to_master_over_ar),
                    onClick = { controller.sendFreshDevicePossessionOverLan(reviewId) },
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                )
                PosPrimaryButton(
                    text = posText(Res.string.pos_setup_s_4_fetch_master_approval_over_lan_en, Res.string.pos_setup_s_4_fetch_master_approval_over_lan_ar),
                    onClick = { controller.fetchApprovedPairingMasterFromLan(reviewId) },
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        OutlinedButton(
            onClick = { showOfflineFiles = !showOfflineFiles },
            enabled = enabled,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().touchTarget(),
        ) {
            Text(
                if (showOfflineFiles) posText(Res.string.pos_setup_hide_advanced_offline_file_pairing_b_en, Res.string.pos_setup_hide_advanced_offline_file_pairing_b_ar)
                else posText(Res.string.pos_setup_advanced_offline_file_pairing_bin_en, Res.string.pos_setup_advanced_offline_file_pairing_bin_ar),
            )
        }
        if (showOfflineFiles) {
            OutlinedButton(
                onClick = { controller.exportFreshDeviceDocument(reviewId, LocalSetupPairingDocumentKind.SDK_IDENTITY) },
                enabled = enabled,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().touchTarget(),
            ) { Text(posText(Res.string.pos_setup_re_read_and_export_original_identity_en, Res.string.pos_setup_re_read_and_export_original_identity_ar)) }
            OutlinedButton(
                onClick = { controller.importFreshDeviceChallenge(reviewId) },
                enabled = enabled && !selected.continuationAttempted &&
                    selected.stage !in setOf(LocalSetupFreshDevicePairingStage.TARGET_RETIREMENT_REVIEW, LocalSetupFreshDevicePairingStage.TARGET_CONTINUATION_UNRESOLVED),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().touchTarget(),
            ) { Text(posText(Res.string.pos_setup_import_review_the_complete_challenge_en, Res.string.pos_setup_import_review_the_complete_challenge_ar)) }
            OutlinedButton(
                onClick = { controller.importUnsignedDevicePairingRetirement(reviewId) },
                enabled = enabled,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().touchTarget(),
            ) {
                Text(
                    if (selected.continuationAttempted || selected.stage == LocalSetupFreshDevicePairingStage.TARGET_CONTINUATION_UNRESOLVED) {
                        posText(Res.string.pos_setup_re_import_exact_retirement_r_for_ori_en, Res.string.pos_setup_re_import_exact_retirement_r_for_ori_ar)
                    } else {
                        posText(Res.string.pos_setup_import_review_the_original_retiremen_en, Res.string.pos_setup_import_review_the_original_retiremen_ar)
                    },
                )
            }
            if (selected.possession != null) {
                OutlinedButton(
                    onClick = { controller.exportFreshDeviceDocument(reviewId, LocalSetupPairingDocumentKind.POSSESSION) },
                    enabled = enabled,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().touchTarget(),
                ) { Text(posText(Res.string.pos_setup_re_read_and_export_original_response_en, Res.string.pos_setup_re_read_and_export_original_response_ar)) }
                OutlinedButton(
                    onClick = { controller.importApprovedPairingMaster(reviewId) },
                    enabled = enabled,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().touchTarget(),
                ) { Text(posText(Res.string.pos_setup_import_review_original_approval_and_en, Res.string.pos_setup_import_review_original_approval_and_ar)) }
                OutlinedButton(
                    onClick = { controller.recoverApprovedPairingMaster(reviewId) },
                    enabled = enabled,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().touchTarget(),
                ) { Text(posText(Res.string.pos_setup_read_only_the_native_verified_origin_en, Res.string.pos_setup_read_only_the_native_verified_origin_ar)) }
            }
        }
    }
}

@Composable
internal fun FastMasterLanPairingCard(
    controller: LocalSetupController,
    view: LocalSetupView,
    selected: LocalSetupFreshDevicePairingView,
    enabled: Boolean,
) {
    val courier = selected.lanCourier
    val suggestedIp = view.lan.networks.firstOrNull {
        LocalLanPairingInviteV1.isAllowedLanInviteHost(it.localAddress) && !it.localAddress.startsWith("127.")
    }?.localAddress
        ?: view.lan.endpoint?.address?.takeIf {
            LocalLanPairingInviteV1.isAllowedLanInviteHost(it) && !it.startsWith("127.")
        }
        ?: ""
    var bindAddress by remember(suggestedIp) { mutableStateOf(suggestedIp) }
    val trimmedBind = bindAddress.trim()
    val isLoopbackAddress = trimmedBind.startsWith("127.")

    PosCard {
        CardHeading(
            posText(Res.string.pos_setup_fast_qr_direct_lan_pairing_en, Res.string.pos_setup_fast_qr_direct_lan_pairing_ar),
            posText(Res.string.pos_setup_pair_a_new_tablet_phone_or_register_en, Res.string.pos_setup_pair_a_new_tablet_phone_or_register_ar),
        )
        courier.statusMessage?.let { msg ->
            Notice(LocalAppLanguage.current.text(msg), caution = courier.statusCaution, code = "POS-PAIR-017", screen = "setup.fresh.pairing.actions")
        }
        if (courier.invite == null) {
            if (trimmedBind.isEmpty()) {
                Notice(
                    posText(Res.string.pos_setup_select_a_detected_branch_wi_fi_lan_i_en, Res.string.pos_setup_select_a_detected_branch_wi_fi_lan_i_ar),
                    info = true)
            } else if (isLoopbackAddress) {
                Notice(
                    posText(Res.string.pos_setup_s_127_x_loopback_addresses_only_work_en, Res.string.pos_setup_s_127_x_loopback_addresses_only_work_ar),
                    caution = true, code = "POS-PAIR-015", screen = "setup.fresh.pairing.actions")
            }
            OutlinedTextField(
                value = bindAddress,
                onValueChange = { bindAddress = it.take(45) },
                enabled = enabled,
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                label = { Text(posText(Res.string.pos_setup_master_private_lan_ipv4_address_en, Res.string.pos_setup_master_private_lan_ipv4_address_ar)) },
                modifier = Modifier.fillMaxWidth(),
            )
            if (view.lan.networks.isNotEmpty()) {
                view.lan.networks.forEach { net ->
                    OutlinedButton(
                        onClick = { bindAddress = net.localAddress },
                        enabled = enabled,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().touchTarget(),
                    ) { Text("${BilingualRtlFormatting.isolateCode(net.interfaceName)} · ${BilingualRtlFormatting.isolateCode(net.localAddress)}") }
                }
            }
            PosPrimaryButton(
                text = posText(Res.string.pos_setup_add_device_lan_en, Res.string.pos_setup_add_device_lan_ar),
                onClick = { controller.startLanPairingCourier(trimmedBind) },
                enabled = enabled && trimmedBind.isNotEmpty() && LocalLanPairingInviteV1.isAllowedLanInviteHost(trimmedBind),
                modifier = Modifier.fillMaxWidth().testTag(PosTestTags.PAIRING_SUBMIT_BUTTON),
            )
        } else {
            courier.matchCode?.let { code ->
                Text(
                    text = "${posText(Res.string.pos_setup_confirm_6digit_code_title_en, Res.string.pos_setup_confirm_6digit_code_title_ar)}: ${BilingualRtlFormatting.isolateCode(code)}",
                )
            }
            courier.manualHostPortHint?.let { hint ->
                Text(
                    text = posText(
                        Res.string.pos_setup_manual_address_help_en,
                        Res.string.pos_setup_manual_address_help_ar,
                        BilingualRtlFormatting.isolateCode(hint),
                    ),
                )
            }
            if (courier.identityReceivedOnLan &&
                (selected.stage == LocalSetupFreshDevicePairingStage.MASTER_IDENTITY_IMPORT ||
                    selected.stage == LocalSetupFreshDevicePairingStage.MASTER_IDENTITY_REVIEW)
            ) {
                PosPrimaryButton(
                    text = posText(Res.string.pos_setup_receive_device_identity_from_lan_en, Res.string.pos_setup_receive_device_identity_from_lan_ar),
                    onClick = { controller.receiveFreshDeviceIdentityFromLan(selected.reviewId) },
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (selected.challenge != null && !selected.retirementAttempted && selected.retirement == null) {
                PosPrimaryButton(
                    text = posText(Res.string.pos_setup_send_challenge_to_new_device_over_la_en, Res.string.pos_setup_send_challenge_to_new_device_over_la_ar),
                    onClick = { controller.publishFreshDeviceChallengeToLan(selected.reviewId) },
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (courier.possessionReceivedOnLan && selected.challenge != null) {
                PosPrimaryButton(
                    text = posText(Res.string.pos_setup_receive_signed_proof_from_lan_en, Res.string.pos_setup_receive_signed_proof_from_lan_ar),
                    onClick = { controller.receiveFreshDevicePossessionFromLan(selected.reviewId) },
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (selected.nativePhase == LocalDevicePairingPhase.APPROVED && selected.challenge?.requested?.masterSdkOriginal != null) {
                PosPrimaryButton(
                    text = posText(Res.string.pos_setup_send_master_approval_to_new_device_o_en, Res.string.pos_setup_send_master_approval_to_new_device_o_ar),
                    onClick = { controller.publishApprovedPairingMasterToLan(selected.reviewId) },
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            OutlinedButton(
                onClick = controller::stopLanPairingCourier,
                enabled = enabled,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().touchTarget(),
            ) { Text(posText(Res.string.pos_setup_stop_qr_lan_pairing_session_en, Res.string.pos_setup_stop_qr_lan_pairing_session_ar)) }
        }
    }
}

@Composable
internal fun FastClientLanPairingCard(
    controller: LocalSetupController,
    selected: LocalSetupFreshDevicePairingView,
    enabled: Boolean,
) {
    val courier = selected.lanCourier
    var rawInviteInput by remember { mutableStateOf("") }

    PosCard {
        CardHeading(
            posText(Res.string.pos_setup_fast_qr_pairing_code_setup_en, Res.string.pos_setup_fast_qr_pairing_code_setup_ar),
            posText(Res.string.pos_setup_scan_the_master_s_qr_code_or_paste_i_en, Res.string.pos_setup_scan_the_master_s_qr_code_or_paste_i_ar),
        )
        courier.statusMessage?.let { msg ->
            Notice(LocalAppLanguage.current.text(msg), caution = courier.statusCaution, code = "POS-PAIR-014", screen = "setup.fresh.pairing.actions")
        }
        courier.invite?.let { inv ->
            ReviewField(posText(Res.string.pos_setup_paired_master_lan_courier_en, Res.string.pos_setup_paired_master_lan_courier_ar), "${inv.hostAddress}:${inv.hostPort}")
            ReviewField(posText(Res.string.pos_setup_verification_code_en, Res.string.pos_setup_verification_code_ar), inv.shortVerificationCode)
        }
        OutlinedTextField(
            value = rawInviteInput,
            onValueChange = { rawInviteInput = it.take(512) },
            enabled = enabled,
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            label = { Text(posText(Res.string.pos_setup_paste_master_pairing_code_ukk1_or_uk_en, Res.string.pos_setup_paste_master_pairing_code_ukk1_or_uk_ar)) },
            modifier = Modifier.fillMaxWidth(),
        )
        PosPrimaryButton(
            text = posText(Res.string.pos_setup_apply_pairing_code_auto_fill_branch_en, Res.string.pos_setup_apply_pairing_code_auto_fill_branch_ar),
            onClick = { controller.acceptLanPairingInvite(rawInviteInput) },
            enabled = enabled && rawInviteInput.isNotBlank(),
            modifier = Modifier.fillMaxWidth().testTag(PosTestTags.PAIRING_SUBMIT_BUTTON),
        )
    }
}

@Composable
internal fun FreshPairingDocumentStatus(document: LocalSetupPairingDocumentView) {
    val name = freshDocumentName(document.kind)
    val result = when (document.outcome) {
        LocalSetupPairingDocumentOutcome.IMPORTED -> posText(Res.string.pos_setup_complete_document_imported_for_revie_en, Res.string.pos_setup_complete_document_imported_for_revie_ar)
        LocalSetupPairingDocumentOutcome.EXPORTED -> posText(Res.string.pos_setup_exact_retained_document_exported_en, Res.string.pos_setup_exact_retained_document_exported_ar)
        LocalSetupPairingDocumentOutcome.CANCELLED -> posText(Res.string.pos_setup_document_transfer_cancelled_en, Res.string.pos_setup_document_transfer_cancelled_ar)
        LocalSetupPairingDocumentOutcome.UNAVAILABLE -> posText(Res.string.pos_setup_document_transfer_unavailable_en, Res.string.pos_setup_document_transfer_unavailable_ar)
    }
    Notice("$name: $result" + (document.byteCount?.let { " ($it ${posText(Res.string.pos_setup_bytes_en, Res.string.pos_setup_bytes_ar)})" } ?: ""))
}

@Composable
internal fun FreshMasterDocumentActions(controller: LocalSetupController, selected: LocalSetupFreshDevicePairingView,
    enabled: Boolean, profile: LocalCompositionSdkProfileV1?, prepareChallenge: () -> Unit) {
    val reviewId = selected.reviewId
    val lanActive = selected.lanCourier.invite != null
    var showOfflineFiles by remember(reviewId, lanActive) { mutableStateOf(!lanActive) }
    if (selected.stage == LocalSetupFreshDevicePairingStage.MASTER_IDENTITY_REVIEW) {
        val namespaceCompatible = selected.identity?.let { it.appId == profile?.appId(it.target.admission.scope) } == true
        FreshExplicitAction(reviewId, enabled && namespaceCompatible,
            posText(Res.string.pos_setup_i_reviewed_this_complete_native_sdk_en, Res.string.pos_setup_i_reviewed_this_complete_native_sdk_ar),
            posText(Res.string.pos_setup_retain_original_request_and_prepare_en, Res.string.pos_setup_retain_original_request_and_prepare_ar), prepareChallenge)
    }
    OutlinedButton(
        onClick = { showOfflineFiles = !showOfflineFiles },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().touchTarget(),
    ) {
        Text(if (showOfflineFiles) posText(Res.string.pos_setup_hide_advanced_offline_file_pairing_b_en, Res.string.pos_setup_hide_advanced_offline_file_pairing_b_ar)
            else posText(Res.string.pos_setup_advanced_offline_file_pairing_bin_en, Res.string.pos_setup_advanced_offline_file_pairing_bin_ar))
    }
    if (showOfflineFiles) {
        if (selected.stage == LocalSetupFreshDevicePairingStage.MASTER_IDENTITY_IMPORT ||
            selected.stage == LocalSetupFreshDevicePairingStage.MASTER_IDENTITY_REVIEW) {
            OutlinedButton(onClick = { controller.importFreshDeviceIdentity(reviewId) }, enabled = enabled,
                modifier = Modifier.fillMaxWidth().touchTarget()) { Text(posText(Res.string.pos_setup_import_the_target_identity_document_en, Res.string.pos_setup_import_the_target_identity_document_ar)) }
        }
        if (selected.challenge != null && !selected.retirementAttempted &&
            selected.retirement == null && selected.stage !in setOf(LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIREMENT_UNRESOLVED,
                LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIRED)) {
            OutlinedButton(onClick = { controller.exportFreshDeviceDocument(reviewId, LocalSetupPairingDocumentKind.CHALLENGE) }, enabled = enabled,
                modifier = Modifier.fillMaxWidth().touchTarget()) { Text(posText(Res.string.pos_setup_re_read_and_export_original_challeng_en, Res.string.pos_setup_re_read_and_export_original_challeng_ar)) }
            OutlinedButton(onClick = { controller.importFreshDevicePossession(reviewId) }, enabled = enabled,
                modifier = Modifier.fillMaxWidth().touchTarget()) { Text(posText(Res.string.pos_setup_import_review_the_exact_response_p_en, Res.string.pos_setup_import_review_the_exact_response_p_ar)) }
            if (selected.nativePhase == LocalDevicePairingPhase.APPROVED && selected.challenge.requested.masterSdkOriginal != null)
                OutlinedButton(onClick = { controller.exportFreshDeviceDocument(reviewId, LocalSetupPairingDocumentKind.APPROVED_MASTER) }, enabled = enabled,
                    modifier = Modifier.fillMaxWidth().touchTarget()) { Text(posText(Res.string.pos_setup_re_read_and_export_original_approval_en, Res.string.pos_setup_re_read_and_export_original_approval_ar)) }
        }
    }
}

@Composable
private fun FreshExplicitAction(reviewId: DomainId, enabled: Boolean, consentText: String, buttonText: String, action: () -> Unit) {
    var consent by remember(reviewId, enabled, consentText) { mutableStateOf(false) }
    Consent(consentText, consent, enabled) { consent = it }
    PosPrimaryButton(
        text = buttonText,
        onClick = { consent = false; action() },
        enabled = enabled && consent,
        modifier = Modifier.fillMaxWidth(),
    )
}

internal fun freshMasterUnsignedRetired(selected: LocalSetupFreshDevicePairingView): Boolean =
    selected.role == LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER && selected.stage == LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIRED &&
        selected.nativePhase == LocalDevicePairingPhase.RETIRED_KNOWN_UNSIGNED && selected.retirement != null

internal fun freshMasterMayLeaveOriginal(selected: LocalSetupFreshDevicePairingView): Boolean = freshMasterUnsignedRetired(selected) ||
    (!selected.retirementAttempted && selected.retirement == null && (!selected.preparationAttempted ||
        selected.stage in setOf(LocalSetupFreshDevicePairingStage.TARGET_PROVED, LocalSetupFreshDevicePairingStage.RETAINED_ADMISSION_HANDOFF)))

private fun freshMasterMayReviewUnsignedRetirement(selected: LocalSetupFreshDevicePairingView): Boolean =
    selected.role == LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER && selected.identity != null && selected.challenge != null &&
        !selected.retirementAttempted && selected.retirement == null &&
        selected.nativePhase in setOf(LocalDevicePairingPhase.PREPARED, LocalDevicePairingPhase.TARGET_PROVED) &&
        selected.stage in setOf(LocalSetupFreshDevicePairingStage.MASTER_CHALLENGE_READY, LocalSetupFreshDevicePairingStage.MASTER_POSSESSION_REVIEW,
            LocalSetupFreshDevicePairingStage.TARGET_PROVED, LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIREMENT_REVIEW)
