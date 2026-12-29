package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.ukkera.pos.app.ui.CardHeading
import com.ukkera.pos.app.ui.ExpandableDetailsSection
import com.ukkera.pos.app.ui.Notice
import com.ukkera.pos.app.ui.PosCard
import com.ukkera.pos.app.ui.ReviewField
import com.ukkera.pos.app.ui.ScopeDetails
import com.ukkera.pos.security.LocalDeviceAdmission
import com.ukkera.pos.security.LocalDevicePairingChallenge
import com.ukkera.pos.security.LocalDevicePairingPhase
import com.ukkera.pos.security.LocalDevicePairingSdkIdentityV2
import com.ukkera.pos.security.LocalDevicePairingTargetPhase
import com.ukkera.pos.security.LocalDevicePairingUnsignedRetirement
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText

@Composable
internal fun FreshRetirementDetails(retirement: LocalDevicePairingUnsignedRetirement) {
    PosCard {
        CardHeading(posText(Res.string.pos_setup_original_unsigned_retirement_certifi_en, Res.string.pos_setup_original_unsigned_retirement_certifi_ar))
        ReviewField(posText(Res.string.pos_setup_exact_retired_original_request_en, Res.string.pos_setup_exact_retired_original_request_ar), retirement.requested.request.requestId.value)
        ExpandableDetailsSection(
            title = posText(Res.string.pos_setup_retirement_cryptographic_details_en, Res.string.pos_setup_retirement_cryptographic_details_ar),
        ) {
            ReviewField(posText(Res.string.pos_setup_exact_retired_original_action_en, Res.string.pos_setup_exact_retired_original_action_ar), retirement.originalActionId.value)
            ReviewField(posText(Res.string.pos_setup_exact_old_challenge_digest_en, Res.string.pos_setup_exact_old_challenge_digest_ar), retirement.originalChallenge.challengeDigest.value)
            ReviewField(posText(Res.string.pos_setup_retirement_lineage_digest_en, Res.string.pos_setup_retirement_lineage_digest_ar), retirement.dispositionDigest.value)
            Notice(
                posText(Res.string.pos_setup_r_is_public_data_importing_or_review_en, Res.string.pos_setup_r_is_public_data_importing_or_review_ar),
            )
            Notice(
                posText(Res.string.pos_setup_keep_the_same_target_key_device_nati_en, Res.string.pos_setup_keep_the_same_target_key_device_nati_ar),
            )
        }
    }
}

@Composable
internal fun FreshIdentityDetails(identity: LocalDevicePairingSdkIdentityV2) {
    PosCard {
        CardHeading(posText(Res.string.pos_setup_complete_original_identity_document_en, Res.string.pos_setup_complete_original_identity_document_ar))
        ReviewField(posText(Res.string.pos_admin_device_en, Res.string.pos_admin_device_ar), identity.target.admission.deviceId.value)
        ReviewField(posText(Res.string.pos_setup_sdk_appid_en, Res.string.pos_setup_sdk_appid_ar), identity.appId.value)
        ReviewField(posText(Res.string.pos_setup_sdk_x25519_fingerprint_en, Res.string.pos_setup_sdk_x25519_fingerprint_ar), identity.fingerprint.value)
        ExpandableDetailsSection(
            title = posText(Res.string.pos_setup_complete_cryptographic_sdk_identity_en, Res.string.pos_setup_complete_cryptographic_sdk_identity_ar),
        ) {
            ReviewField(posText(Res.string.pos_setup_original_sdk_acquisition_en, Res.string.pos_setup_original_sdk_acquisition_ar), identity.originalAcquisitionId.value)
            ReviewField(posText(Res.string.pos_setup_original_native_preparation_en, Res.string.pos_setup_original_native_preparation_ar), identity.originalPreparationId.value)
            ReviewField(posText(Res.string.pos_setup_complete_identity_digest_en, Res.string.pos_setup_complete_identity_digest_ar), identity.descriptorDigest.value)
            FreshAdmissionFields(identity.target.admission, posText(Res.string.pos_setup_exact_requested_revision_zero_target_en, Res.string.pos_setup_exact_requested_revision_zero_target_ar))
            ReviewField(posText(Res.string.pos_setup_native_key_id_en, Res.string.pos_setup_native_key_id_ar), identity.target.keyId.value)
            ReviewField(posText(Res.string.pos_setup_native_target_descriptor_digest_en, Res.string.pos_setup_native_target_descriptor_digest_ar), identity.target.descriptorDigest.value)
            ReviewField(posText(Res.string.pos_setup_native_p_256_public_point_en, Res.string.pos_setup_native_p_256_public_point_ar), freshPublicHex(identity.target.copyPublicPoint()))
            InstalledIdentityFields(sdkIdentityInstalledApplicationFields(identity))
            ReviewField(posText(Res.string.pos_setup_sdk_peerid_en, Res.string.pos_setup_sdk_peerid_ar), identity.peerId.value)
            ReviewField(posText(Res.string.pos_setup_canonical_sdk_pairing_qr_text_en, Res.string.pos_setup_canonical_sdk_pairing_qr_text_ar), identity.pairingQr)
            Notice(
                posText(Res.string.pos_setup_native_p_256_and_sdk_x25519_are_dist_en, Res.string.pos_setup_native_p_256_and_sdk_x25519_are_dist_ar),
            )
        }
    }
}

@Composable
internal fun FreshAdmissionDetails(admission: LocalDeviceAdmission, title: String) {
    PosCard {
        FreshAdmissionFields(admission, title)
    }
}

@Composable
private fun FreshAdmissionFields(admission: LocalDeviceAdmission, title: String) {
    CardHeading(title)
    ReviewField(posText(Res.string.pos_admin_device_en, Res.string.pos_admin_device_ar), admission.deviceId.value)
    ReviewField(
        posText(Res.string.pos_setup_admission_value_in_this_original_dat_en, Res.string.pos_setup_admission_value_in_this_original_dat_ar),
        if (admission.admitted) posText(Res.string.pos_admin_admitted_en, Res.string.pos_admin_admitted_ar) else posText(Res.string.pos_setup_not_admitted_en, Res.string.pos_setup_not_admitted_ar),
        code = false,
    )
    ExpandableDetailsSection(
        title = posText(Res.string.pos_setup_admission_scope_keys_en, Res.string.pos_setup_admission_scope_keys_ar),
    ) {
        ScopeDetails(admission.scope)
        ReviewField(posText(Res.string.pos_admin_admission_revision_en, Res.string.pos_admin_admission_revision_ar), admission.revision.value.toString())
        ReviewField(posText(Res.string.pos_setup_native_public_key_identifier_en, Res.string.pos_setup_native_public_key_identifier_ar), admission.publicKeyIdentifier ?: posText(Res.string.pos_admin_absent_en, Res.string.pos_admin_absent_ar))
        ReviewField(posText(Res.string.pos_setup_native_public_fingerprint_en, Res.string.pos_setup_native_public_fingerprint_ar), admission.publicFingerprint ?: posText(Res.string.pos_admin_absent_en, Res.string.pos_admin_absent_ar))
        ReviewField(posText(Res.string.pos_setup_complete_capability_descriptions_en, Res.string.pos_setup_complete_capability_descriptions_ar), capabilitiesText(admission.capabilities))
    }
}

@Composable
internal fun FreshChallengeDetails(challenge: LocalDevicePairingChallenge) {
    PosCard {
        CardHeading(posText(Res.string.pos_setup_complete_original_challenge_c_en, Res.string.pos_setup_complete_original_challenge_c_ar))
        Notice(
            posText(Res.string.pos_setup_this_is_unsigned_master_data_review_en, Res.string.pos_setup_this_is_unsigned_master_data_review_ar),
        )
        ReviewField(posText(Res.string.pos_setup_company_en, Res.string.pos_setup_company_ar), challenge.companyName, code = false)
        ReviewField(posText(Res.string.pos_setup_named_company_head_en, Res.string.pos_setup_named_company_head_ar), challenge.headName, code = false)
        ReviewField(posText(Res.string.pos_setup_exact_head_login_en, Res.string.pos_setup_exact_head_login_ar), challenge.headLogin)
        challenge.requested.masterSdkOriginal?.let { master ->
            ReviewField(posText(Res.string.pos_setup_original_master_name_en, Res.string.pos_setup_original_master_name_ar), master.exactDeviceName, code = false)
            ReviewField(posText(Res.string.pos_setup_master_sdk_fingerprint_en, Res.string.pos_setup_master_sdk_fingerprint_ar), master.fingerprint.value)
        } ?: Notice(
            posText(Res.string.pos_setup_this_historical_challenge_does_not_i_en, Res.string.pos_setup_this_historical_challenge_does_not_i_ar),
            caution = true, code = "POS-PAIR-019", screen = "setup.fresh.pairing.details")
        ReviewField(
            posText(Res.string.pos_setup_full_retained_admission_census_count_en, Res.string.pos_setup_full_retained_admission_census_count_ar),
            challenge.requested.retainedAdmissions.size.toString(),
        )
        ExpandableDetailsSection(
            title = posText(Res.string.pos_setup_complete_challenge_cryptographic_lin_en, Res.string.pos_setup_complete_challenge_cryptographic_lin_ar),
        ) {
            ReviewField(posText(Res.string.pos_setup_original_action_en, Res.string.pos_setup_original_action_ar), challenge.originalActionId.value)
            ReviewField(posText(Res.string.pos_admin_original_request_en, Res.string.pos_admin_original_request_ar), challenge.requested.request.requestId.value)
            ReviewField(posText(Res.string.pos_setup_exact_purpose_en, Res.string.pos_setup_exact_purpose_ar), challenge.purpose)
            ReviewField(posText(Res.string.pos_setup_protected_request_action_en, Res.string.pos_setup_protected_request_action_ar), challenge.requested.request.action.name)
            ReviewField(posText(Res.string.pos_setup_protected_request_target_en, Res.string.pos_setup_protected_request_target_ar), challenge.requested.request.targetId.value)
            ReviewField(posText(Res.string.pos_setup_complete_challenge_digest_en, Res.string.pos_setup_complete_challenge_digest_ar), challenge.challengeDigest.value)
            ReviewField(posText(Res.string.pos_setup_complete_requested_definition_digest_en, Res.string.pos_setup_complete_requested_definition_digest_ar), challenge.requested.definitionDigest.value)
            ReviewField(posText(Res.string.pos_setup_exact_protected_request_digest_en, Res.string.pos_setup_exact_protected_request_digest_ar), challenge.requested.request.contentDigest.value)
            challenge.requested.masterSdkOriginal?.let { master ->
                CardHeading(posText(Res.string.pos_setup_selected_original_master_sdk_identit_en, Res.string.pos_setup_selected_original_master_sdk_identit_ar))
                ReviewField(posText(Res.string.pos_setup_master_sdk_appid_en, Res.string.pos_setup_master_sdk_appid_ar), master.appId.value)
                ReviewField(posText(Res.string.pos_setup_master_sdk_peer_id_en, Res.string.pos_setup_master_sdk_peer_id_ar), master.peerId.value)
                ReviewField(posText(Res.string.pos_setup_master_sdk_pairing_qr_en, Res.string.pos_setup_master_sdk_pairing_qr_ar), master.pairingQr)
                ReviewField(posText(Res.string.pos_setup_original_master_sdk_acquisition_en, Res.string.pos_setup_original_master_sdk_acquisition_ar), master.originalAcquisitionId.value)
                ReviewField(posText(Res.string.pos_setup_complete_master_original_digest_en, Res.string.pos_setup_complete_master_original_digest_ar), master.descriptorDigest.value)
                ReviewField(posText(Res.string.pos_setup_master_installed_platform_en, Res.string.pos_setup_master_installed_platform_ar), master.installedTarget.platform.name)
                master.installedTarget.androidTarget?.let { installed ->
                    ReviewField(posText(Res.string.pos_setup_master_installed_application_id_en, Res.string.pos_setup_master_installed_application_id_ar), installed.applicationId)
                    ReviewField(posText(Res.string.pos_setup_master_installed_application_uid_en, Res.string.pos_setup_master_installed_application_uid_ar), installed.applicationUid.toString())
                    ReviewField(posText(Res.string.pos_setup_master_apk_signer_sha_256_en, Res.string.pos_setup_master_apk_signer_sha_256_ar), installed.apkSignerSha256)
                    ReviewField(posText(Res.string.pos_setup_master_android_id_commitment_en, Res.string.pos_setup_master_android_id_commitment_ar), installed.androidIdCommitment)
                }
                master.installedTarget.nativeTarget?.let { native ->
                    InstalledIdentityFields(installedIdentityTargetFields(native, masterPrefix = true))
                }
                ReviewField(posText(Res.string.pos_setup_master_original_p1_delegation_digest_en, Res.string.pos_setup_master_original_p1_delegation_digest_ar), master.allocation.p1DelegationDigest.value)
                ReviewField(posText(Res.string.pos_setup_master_original_p1_preparation_diges_en, Res.string.pos_setup_master_original_p1_preparation_diges_ar), master.allocation.p1PreparationDigest.value)
                ReviewField(posText(Res.string.pos_setup_master_original_native_public_point_en, Res.string.pos_setup_master_original_native_public_point_ar), freshPublicHex(master.allocation.copyTargetPublicKey()))
                Notice(
                    posText(Res.string.pos_setup_these_unsigned_details_record_the_ma_en, Res.string.pos_setup_these_unsigned_details_record_the_ma_ar),
                    info = true)
            }
            val origin = challenge.reviewContext; val ids = origin.coordinates
            CardHeading(posText(Res.string.pos_setup_original_master_allocation_and_insta_en, Res.string.pos_setup_original_master_allocation_and_insta_ar))
            ScopeDetails(ids.scope)
            ReviewField(posText(Res.string.pos_setup_allocation_en, Res.string.pos_setup_allocation_ar), ids.allocationId.value)
            ReviewField(posText(Res.string.pos_setup_installation_en, Res.string.pos_setup_installation_ar), ids.installationId.value)
            ReviewField(posText(Res.string.pos_setup_assignment_en, Res.string.pos_setup_assignment_ar), ids.assignmentId.value)
            ReviewField(posText(Res.string.pos_setup_original_cohost_device_en, Res.string.pos_setup_original_cohost_device_ar), ids.deviceId.value)
            ReviewField(posText(Res.string.pos_setup_original_storage_instance_en, Res.string.pos_setup_original_storage_instance_ar), ids.storageInstanceId.value)
            ReviewField(posText(Res.string.pos_setup_original_storage_key_id_en, Res.string.pos_setup_original_storage_key_id_ar), ids.storageKeyId.value)
            ReviewField(posText(Res.string.pos_setup_original_pepper_key_id_en, Res.string.pos_setup_original_pepper_key_id_ar), ids.pepperKeyId.value)
            ReviewField(posText(Res.string.pos_setup_original_target_signing_key_id_en, Res.string.pos_setup_original_target_signing_key_id_ar), ids.targetSigningKeyId.value)
            ReviewField(posText(Res.string.pos_setup_original_first_actor_en, Res.string.pos_setup_original_first_actor_ar), ids.firstActorId.value)
            ReviewField(posText(Res.string.pos_setup_original_allocation_digest_en, Res.string.pos_setup_original_allocation_digest_ar), origin.allocationDigest.value)
            ReviewField(posText(Res.string.pos_setup_original_native_binding_digest_en, Res.string.pos_setup_original_native_binding_digest_ar), origin.bindingDigest.value)
            ReviewField(posText(Res.string.pos_setup_original_installation_request_en, Res.string.pos_setup_original_installation_request_ar), origin.installationRequestId.value)
            ReviewField(posText(Res.string.pos_setup_original_installation_definition_dig_en, Res.string.pos_setup_original_installation_definition_dig_ar), origin.installationDefinitionDigest.value)
            ReviewField(posText(Res.string.pos_setup_original_installation_receipt_digest_en, Res.string.pos_setup_original_installation_receipt_digest_ar), origin.installationReceiptDigest.value)
            ReviewField(posText(Res.string.pos_setup_original_authority_epoch_en, Res.string.pos_setup_original_authority_epoch_ar), origin.authorityEpoch.value.toString())
            CardHeading(posText(Res.string.pos_setup_original_company_root_and_head_autho_en, Res.string.pos_setup_original_company_root_and_head_autho_ar))
            ReviewField(posText(Res.string.pos_setup_root_id_en, Res.string.pos_setup_root_id_ar), origin.rootId.value)
            ReviewField(posText(Res.string.pos_setup_root_key_id_en, Res.string.pos_setup_root_key_id_ar), origin.rootKeyId.value)
            ReviewField(posText(Res.string.pos_setup_root_document_digest_en, Res.string.pos_setup_root_document_digest_ar), origin.rootDocumentDigest.value)
            ReviewField(posText(Res.string.pos_setup_root_fingerprint_en, Res.string.pos_setup_root_fingerprint_ar), origin.rootFingerprint)
            ReviewField(posText(Res.string.pos_setup_original_founding_action_en, Res.string.pos_setup_original_founding_action_ar), origin.foundingActionId.value)
            ReviewField(posText(Res.string.pos_setup_original_head_authority_en, Res.string.pos_setup_original_head_authority_ar), origin.headAuthorityId.value)
            ReviewField(posText(Res.string.pos_setup_original_head_enrollment_en, Res.string.pos_setup_original_head_enrollment_ar), origin.headEnrollmentId.value)
            ReviewField(posText(Res.string.pos_setup_prepared_head_account_revision_en, Res.string.pos_setup_prepared_head_account_revision_ar), origin.accountRevision.toString())
            ReviewField(posText(Res.string.pos_setup_prepared_head_credential_revision_en, Res.string.pos_setup_prepared_head_credential_revision_ar), origin.credentialRevision.toString())
            ReviewField(posText(Res.string.pos_setup_prepared_head_retained_revision_en, Res.string.pos_setup_prepared_head_retained_revision_ar), origin.retainedRevision.toString())
            CardHeading(posText(Res.string.pos_setup_original_history_and_timing_data_en, Res.string.pos_setup_original_history_and_timing_data_ar))
            val head = origin.preparationParent
            ReviewField(posText(Res.string.pos_setup_preparation_parent_history_sequence_en, Res.string.pos_setup_preparation_parent_history_sequence_ar), head.historySequence.toString())
            ReviewField(posText(Res.string.pos_setup_preparation_parent_history_digest_en, Res.string.pos_setup_preparation_parent_history_digest_ar), head.historyDigest.value)
            ReviewField(posText(Res.string.pos_setup_installation_genesis_digest_en, Res.string.pos_setup_installation_genesis_digest_ar), head.installationGenesisDigest.value)
            ReviewField(posText(Res.string.pos_setup_parent_command_epoch_en, Res.string.pos_setup_parent_command_epoch_ar), head.commandEpoch.toString())
            ReviewField(posText(Res.string.pos_setup_parent_command_sequence_en, Res.string.pos_setup_parent_command_sequence_ar), head.commandSequence.toString())
            ReviewField(posText(Res.string.pos_setup_parent_command_digest_en, Res.string.pos_setup_parent_command_digest_ar), head.commandDigest.value)
            ReviewField(posText(Res.string.pos_setup_parent_role_commitment_en, Res.string.pos_setup_parent_role_commitment_ar), head.roleCommitment.value)
            ReviewField(posText(Res.string.pos_setup_parent_recovery_commitment_en, Res.string.pos_setup_parent_recovery_commitment_ar), head.recoveryCommitment.value)
            ReviewField(posText(Res.string.pos_setup_preparation_anchor_digest_en, Res.string.pos_setup_preparation_anchor_digest_ar), origin.preparationAnchorDigest.value)
            ReviewField(posText(Res.string.pos_setup_master_os_boot_count_en, Res.string.pos_setup_master_os_boot_count_ar), origin.osBootCount.toString())
            ReviewField(posText(Res.string.pos_setup_master_observation_issuer_en, Res.string.pos_setup_master_observation_issuer_ar), origin.observationIssuerContextId.value)
            ReviewField(posText(Res.string.pos_setup_master_observation_boot_id_en, Res.string.pos_setup_master_observation_boot_id_ar), origin.observationBootId.value)
            ReviewField(posText(Res.string.pos_setup_master_original_observed_elapsed_mil_en, Res.string.pos_setup_master_original_observed_elapsed_mil_ar), origin.observationElapsedMillis.toString())
            ReviewField(posText(Res.string.pos_setup_master_original_deadline_elapsed_mil_en, Res.string.pos_setup_master_original_deadline_elapsed_mil_ar), origin.deadlineElapsedMillis.toString())
            ReviewField(posText(Res.string.pos_setup_original_public_nonce_en, Res.string.pos_setup_original_public_nonce_ar), freshPublicHex(origin.copyNonceBytes()))
            ReviewField(posText(Res.string.pos_setup_original_nonce_digest_en, Res.string.pos_setup_original_nonce_digest_ar), origin.nonceDigest.value)
            ReviewField(posText(Res.string.pos_setup_previous_unsigned_retirement_link_en, Res.string.pos_setup_previous_unsigned_retirement_link_ar), origin.previousUnsignedRetirementDigest?.value ?: posText(Res.string.pos_admin_absent_en, Res.string.pos_admin_absent_ar))
            FreshAdmissionFields(challenge.requested.admission, posText(Res.string.pos_setup_complete_requested_target_admission_en, Res.string.pos_setup_complete_requested_target_admission_ar))
            Notice(
                posText(Res.string.pos_setup_every_retained_admission_below_belon_en, Res.string.pos_setup_every_retained_admission_below_belon_ar),
            )
        }
    }
}

@Composable
internal fun capabilitiesText(codes: Set<String>): String = codes.sorted().joinToString("\n").ifEmpty { posText(Res.string.pos_admin_none_en, Res.string.pos_admin_none_ar) }

internal fun freshPublicHex(bytes: ByteArray): String = try {
    val alphabet = "0123456789abcdef"
    buildString(bytes.size * 2) { bytes.forEach { val n = it.toInt() and 255; append(alphabet[n ushr 4]); append(alphabet[n and 15]) } }
} finally { bytes.fill(0) }

@Composable
internal fun freshDocumentName(kind: LocalSetupPairingDocumentKind): String = when (kind) {
    LocalSetupPairingDocumentKind.SDK_IDENTITY -> posText(Res.string.pos_setup_identity_i_en, Res.string.pos_setup_identity_i_ar)
    LocalSetupPairingDocumentKind.CHALLENGE -> posText(Res.string.pos_setup_challenge_c_en, Res.string.pos_setup_challenge_c_ar)
    LocalSetupPairingDocumentKind.POSSESSION -> posText(Res.string.pos_setup_response_p_en, Res.string.pos_setup_response_p_ar)
    LocalSetupPairingDocumentKind.UNSIGNED_RETIREMENT -> posText(Res.string.pos_setup_retirement_r_en, Res.string.pos_setup_retirement_r_ar)
    LocalSetupPairingDocumentKind.APPROVED_MASTER -> posText(Res.string.pos_setup_original_approval_root_en, Res.string.pos_setup_original_approval_root_ar)
}

@Composable
internal fun freshPairingStageText(stage: LocalSetupFreshDevicePairingStage): String = when (stage) {
    LocalSetupFreshDevicePairingStage.TARGET_INPUT -> posText(Res.string.pos_setup_enter_exact_descriptive_inputs_then_en, Res.string.pos_setup_enter_exact_descriptive_inputs_then_ar)
    LocalSetupFreshDevicePairingStage.TARGET_INPUT_REVIEW -> posText(Res.string.pos_setup_the_target_request_is_reviewed_data_en, Res.string.pos_setup_the_target_request_is_reviewed_data_ar)
    LocalSetupFreshDevicePairingStage.TARGET_PREPARATION_UNRESOLVED -> posText(Res.string.pos_setup_native_target_preparation_was_entere_en, Res.string.pos_setup_native_target_preparation_was_entere_ar)
    LocalSetupFreshDevicePairingStage.TARGET_KEY_READY -> posText(Res.string.pos_setup_the_original_native_target_is_retain_en, Res.string.pos_setup_the_original_native_target_is_retain_ar)
    LocalSetupFreshDevicePairingStage.SDK_ACQUISITION_UNRESOLVED -> posText(Res.string.pos_setup_original_sdk_acquisition_is_unresolv_en, Res.string.pos_setup_original_sdk_acquisition_is_unresolv_ar)
    LocalSetupFreshDevicePairingStage.SDK_IDENTITY_READY -> posText(Res.string.pos_setup_the_exact_original_identity_is_avail_en, Res.string.pos_setup_the_exact_original_identity_is_avail_ar)
    LocalSetupFreshDevicePairingStage.TARGET_CHALLENGE_REVIEW -> posText(Res.string.pos_setup_review_the_entire_original_challenge_en, Res.string.pos_setup_review_the_entire_original_challenge_ar)
    LocalSetupFreshDevicePairingStage.TARGET_RESPONSE_UNRESOLVED -> posText(Res.string.pos_setup_the_original_signing_intent_attempt_en, Res.string.pos_setup_the_original_signing_intent_attempt_ar)
    LocalSetupFreshDevicePairingStage.TARGET_POSSESSION_READY -> posText(Res.string.pos_setup_the_original_target_response_is_reta_en, Res.string.pos_setup_the_original_target_response_is_reta_ar)
    LocalSetupFreshDevicePairingStage.TARGET_RETIREMENT_REVIEW -> posText(Res.string.pos_setup_the_imported_retirement_r_is_data_re_en, Res.string.pos_setup_the_imported_retirement_r_is_data_re_ar)
    LocalSetupFreshDevicePairingStage.TARGET_CONTINUATION_UNRESOLVED -> posText(Res.string.pos_setup_the_exact_original_successor_allocat_en, Res.string.pos_setup_the_exact_original_successor_allocat_ar)
    LocalSetupFreshDevicePairingStage.TARGET_CONTINUATION_READY -> posText(Res.string.pos_setup_the_same_native_target_completed_and_en, Res.string.pos_setup_the_same_native_target_completed_and_ar)
    LocalSetupFreshDevicePairingStage.MASTER_IDENTITY_IMPORT -> posText(Res.string.pos_setup_import_the_original_target_identity_en, Res.string.pos_setup_import_the_original_target_identity_ar)
    LocalSetupFreshDevicePairingStage.MASTER_IDENTITY_REVIEW -> posText(Res.string.pos_setup_review_the_complete_imported_target_en, Res.string.pos_setup_review_the_complete_imported_target_ar)
    LocalSetupFreshDevicePairingStage.MASTER_PREPARATION_UNRESOLVED -> posText(Res.string.pos_setup_the_exact_original_master_request_re_en, Res.string.pos_setup_the_exact_original_master_request_re_ar)
    LocalSetupFreshDevicePairingStage.MASTER_CHALLENGE_READY -> posText(Res.string.pos_setup_the_exact_retained_original_challeng_en, Res.string.pos_setup_the_exact_retained_original_challeng_ar)
    LocalSetupFreshDevicePairingStage.MASTER_POSSESSION_REVIEW -> posText(Res.string.pos_setup_review_the_exact_imported_response_t_en, Res.string.pos_setup_review_the_exact_imported_response_t_ar)
    LocalSetupFreshDevicePairingStage.MASTER_PROOF_UNRESOLVED -> posText(Res.string.pos_setup_original_master_proof_confirmation_i_en, Res.string.pos_setup_original_master_proof_confirmation_i_ar)
    LocalSetupFreshDevicePairingStage.TARGET_PROVED -> posText(Res.string.pos_setup_the_actual_original_master_confirmed_a0304a_en, Res.string.pos_setup_the_actual_original_master_confirmed_a0304a_ar)
    LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIREMENT_REVIEW -> posText(Res.string.pos_setup_review_this_complete_original_challe_en, Res.string.pos_setup_review_this_complete_original_challe_ar)
    LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIREMENT_UNRESOLVED -> posText(Res.string.pos_setup_the_exact_original_retirement_intent_en, Res.string.pos_setup_the_exact_original_retirement_intent_ar)
    LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIRED -> posText(Res.string.pos_setup_the_actual_original_master_confirmed_2cb508_en, Res.string.pos_setup_the_actual_original_master_confirmed_2cb508_ar)
    LocalSetupFreshDevicePairingStage.RETAINED_ADMISSION_HANDOFF -> posText(Res.string.pos_setup_an_actual_approved_original_was_re_r_en, Res.string.pos_setup_an_actual_approved_original_was_re_r_ar)
    LocalSetupFreshDevicePairingStage.ORIGINAL_UNAVAILABLE -> posText(Res.string.pos_setup_the_exact_original_is_unavailable_or_en, Res.string.pos_setup_the_exact_original_is_unavailable_or_ar)
    LocalSetupFreshDevicePairingStage.TARGET_MASTER_REVIEW -> posText(Res.string.pos_setup_review_the_original_approval_root_tr_en, Res.string.pos_setup_review_the_original_approval_root_tr_ar)
    LocalSetupFreshDevicePairingStage.TARGET_MASTER_UNRESOLVED -> posText(Res.string.pos_setup_original_master_import_remains_unres_en, Res.string.pos_setup_original_master_import_remains_unres_ar)
    LocalSetupFreshDevicePairingStage.TARGET_MASTER_VERIFIED -> posText(Res.string.pos_setup_the_native_owner_verified_the_select_en, Res.string.pos_setup_the_native_owner_verified_the_select_ar)
}

@Composable
internal fun freshMasterNativePhaseText(phase: LocalDevicePairingPhase): String = when (phase) {
    LocalDevicePairingPhase.PREPARED -> posText(Res.string.pos_setup_original_prepared_unsigned_en, Res.string.pos_setup_original_prepared_unsigned_ar)
    LocalDevicePairingPhase.TARGET_PROVED -> posText(Res.string.pos_setup_original_target_proof_confirmed_unsi_en, Res.string.pos_setup_original_target_proof_confirmed_unsi_ar)
    LocalDevicePairingPhase.HEAD_CONSENT_INTENT -> posText(Res.string.pos_setup_original_head_consent_intent_en, Res.string.pos_setup_original_head_consent_intent_ar)
    LocalDevicePairingPhase.SIGNING_INTENT -> posText(Res.string.pos_setup_original_root_endorsement_signing_in_en, Res.string.pos_setup_original_root_endorsement_signing_in_ar)
    LocalDevicePairingPhase.APPROVED -> posText(Res.string.pos_setup_original_head_approval_retained_en, Res.string.pos_setup_original_head_approval_retained_ar)
    LocalDevicePairingPhase.UNSIGNED_RETIREMENT_SIGNING_INTENT -> posText(Res.string.pos_setup_original_unsigned_retirement_signing_e1f17b_en, Res.string.pos_setup_original_unsigned_retirement_signing_e1f17b_ar)
    LocalDevicePairingPhase.RETIRED_KNOWN_UNSIGNED -> posText(Res.string.pos_setup_original_known_unsigned_retirement_r_en, Res.string.pos_setup_original_known_unsigned_retirement_r_ar)
}

@Composable
internal fun freshTargetNativePhaseText(phase: LocalDevicePairingTargetPhase): String = when (phase) {
    LocalDevicePairingTargetPhase.KEY_GENERATION_INTENT -> posText(Res.string.pos_setup_original_key_generation_intent_en, Res.string.pos_setup_original_key_generation_intent_ar)
    LocalDevicePairingTargetPhase.KEY_METADATA_SIGNING_INTENT -> posText(Res.string.pos_setup_original_key_metadata_signing_intent_en, Res.string.pos_setup_original_key_metadata_signing_intent_ar)
    LocalDevicePairingTargetPhase.KEY_READY -> posText(Res.string.pos_setup_original_key_retained_en, Res.string.pos_setup_original_key_retained_ar)
    LocalDevicePairingTargetPhase.RESPONSE_SIGNING_INTENT -> posText(Res.string.pos_setup_original_response_signing_intent_en, Res.string.pos_setup_original_response_signing_intent_ar)
    LocalDevicePairingTargetPhase.RESPONSE_COMPLETED -> posText(Res.string.pos_setup_original_response_retained_en, Res.string.pos_setup_original_response_retained_ar)
    LocalDevicePairingTargetPhase.RESPONSE_ALLOCATION_SIGNING_INTENT -> posText(Res.string.pos_setup_original_response_allocation_signing_en, Res.string.pos_setup_original_response_allocation_signing_ar)
    LocalDevicePairingTargetPhase.RESPONSE_ALLOCATION_READY -> posText(Res.string.pos_setup_original_response_allocation_retaine_en, Res.string.pos_setup_original_response_allocation_retaine_ar)
    LocalDevicePairingTargetPhase.SDK_ACQUISITION_INTENT -> posText(Res.string.pos_setup_original_sdk_acquisition_intent_en, Res.string.pos_setup_original_sdk_acquisition_intent_ar)
    LocalDevicePairingTargetPhase.SDK_METADATA_SIGNING_INTENT -> posText(Res.string.pos_setup_original_sdk_metadata_signing_intent_en, Res.string.pos_setup_original_sdk_metadata_signing_intent_ar)
    LocalDevicePairingTargetPhase.SDK_READY -> posText(Res.string.pos_setup_original_sdk_identity_retained_en, Res.string.pos_setup_original_sdk_identity_retained_ar)
}

internal val FRESH_PAIRING_UNRESOLVED_STAGES = setOf(LocalSetupFreshDevicePairingStage.TARGET_PREPARATION_UNRESOLVED,
    LocalSetupFreshDevicePairingStage.SDK_ACQUISITION_UNRESOLVED, LocalSetupFreshDevicePairingStage.TARGET_RESPONSE_UNRESOLVED,
    LocalSetupFreshDevicePairingStage.MASTER_PREPARATION_UNRESOLVED, LocalSetupFreshDevicePairingStage.MASTER_PROOF_UNRESOLVED,
    LocalSetupFreshDevicePairingStage.MASTER_UNSIGNED_RETIREMENT_UNRESOLVED, LocalSetupFreshDevicePairingStage.TARGET_CONTINUATION_UNRESOLVED,
    LocalSetupFreshDevicePairingStage.ORIGINAL_UNAVAILABLE, LocalSetupFreshDevicePairingStage.TARGET_MASTER_UNRESOLVED)
