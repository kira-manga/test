package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.ui.*
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText

/** Restoring this original Client never creates replacement keys or journals. */
@Composable
internal fun LocalSetupRetainedReadmissionScreen(controller: LocalSetupController, view: LocalSetupView,
    language: AppLanguage, onLanguageChange: (AppLanguage) -> Unit, modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null) {
    val selected = view.retainedReadmission ?: return
    val enabled = !view.locked && view.work == null && view.problem != LocalSetupProblem.CLOSE_UNCONFIRMED
    CompositionLocalProvider(LocalAppLanguage provides language, LocalLayoutDirection provides language.direction) {
        PosTheme {
            Surface(modifier.fillMaxSize(), color = CanvasBg) {
                Column(Modifier.fillMaxSize()) {
                    SetupToolbar(
                        controller = controller,
                        language = language,
                        change = onLanguageChange,
                        back = onBack,
                        title = posText(Res.string.pos_setup_restore_this_client_s_access_en, Res.string.pos_setup_restore_this_client_s_access_ar),
                    )
                    Box(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
                        LazyColumn(
                            Modifier.widthIn(max = 760.dp).fillMaxSize().padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            item {
                                PosCard {
                                    Notice(posText(Res.string.pos_setup_the_previous_connection_has_been_clo_en, Res.string.pos_setup_the_previous_connection_has_been_clo_ar))
                                    ReviewField(posText(Res.string.pos_admin_device_en, Res.string.pos_admin_device_ar), selected.deviceId.value)
                                    ReviewField(posText(Res.string.pos_setup_original_company_fingerprint_en, Res.string.pos_setup_original_company_fingerprint_ar), selected.rootFingerprint)
                                    view.work?.let { CircularProgressIndicator(); Text(workText(it)) }
                                    view.problem?.let { Notice(problemText(it), caution = true, code = "POS-SET-035", screen = "setup.retained.readmission.screen") }
                                    view.nativeProblem?.let { Notice(problemText(it), caution = true, code = "POS-SET-034", screen = "setup.retained.readmission.screen") }
                                    selected.challenge?.let { challenge ->
                                        ReviewField(posText(Res.string.pos_setup_company_en, Res.string.pos_setup_company_ar), challenge.companyName, code = false)
                                        ReviewField(posText(Res.string.pos_setup_named_company_head_en, Res.string.pos_setup_named_company_head_ar), challenge.headName, code = false)
                                        ReviewField(posText(Res.string.pos_setup_readmission_revision_en, Res.string.pos_setup_readmission_revision_ar), challenge.requested.admission.revision.value.toString())
                                    }
                                    Notice(when (selected.stage) {
                                        LocalSetupRetainedReadmissionStage.AWAITING_CHALLENGE -> posText(Res.string.pos_setup_import_the_new_reinstatement_challen_en, Res.string.pos_setup_import_the_new_reinstatement_challen_ar)
                                        LocalSetupRetainedReadmissionStage.CHALLENGE_REVIEW -> posText(Res.string.pos_setup_review_this_request_before_proving_p_en, Res.string.pos_setup_review_this_request_before_proving_p_ar)
                                        LocalSetupRetainedReadmissionStage.RESPONSE_UNRESOLVED -> posText(Res.string.pos_setup_the_response_outcome_is_unresolved_r_en, Res.string.pos_setup_the_response_outcome_is_unresolved_r_ar)
                                        LocalSetupRetainedReadmissionStage.POSSESSION_READY -> posText(Res.string.pos_setup_return_the_response_to_the_master_co_en, Res.string.pos_setup_return_the_response_to_the_master_co_ar)
                                        LocalSetupRetainedReadmissionStage.MASTER_REVIEW -> posText(Res.string.pos_setup_verify_the_imported_approval_against_en, Res.string.pos_setup_verify_the_imported_approval_against_ar)
                                        LocalSetupRetainedReadmissionStage.APPROVAL_UNRESOLVED -> posText(Res.string.pos_setup_approval_import_is_unresolved_read_t_en, Res.string.pos_setup_approval_import_is_unresolved_read_t_ar)
                                        LocalSetupRetainedReadmissionStage.VERIFIED -> posText(Res.string.pos_setup_the_new_approval_is_retained_after_t_en, Res.string.pos_setup_the_new_approval_is_retained_after_t_ar)
                                        LocalSetupRetainedReadmissionStage.RECOVERY_REQUIRED -> posText(Res.string.pos_setup_native_recovery_is_required_existing_en, Res.string.pos_setup_native_recovery_is_required_existing_ar)
                                    }, caution = selected.stage in setOf(LocalSetupRetainedReadmissionStage.RESPONSE_UNRESOLVED,
                                        LocalSetupRetainedReadmissionStage.APPROVAL_UNRESOLVED, LocalSetupRetainedReadmissionStage.RECOVERY_REQUIRED), code = "POS-SET-033", screen = "setup.retained.readmission.screen")
                                    if (selected.stage in setOf(LocalSetupRetainedReadmissionStage.AWAITING_CHALLENGE,
                                            LocalSetupRetainedReadmissionStage.CHALLENGE_REVIEW, LocalSetupRetainedReadmissionStage.VERIFIED))
                                        OutlinedButton(onClick = { controller.importRetainedReadmissionDocument(selected.reviewId, LocalSetupPairingDocumentKind.CHALLENGE) },
                                            enabled = enabled, modifier = Modifier.fillMaxWidth().touchTarget()) { Text(posText(Res.string.pos_setup_import_reinstatement_challenge_en, Res.string.pos_setup_import_reinstatement_challenge_ar)) }
                                    if (selected.stage == LocalSetupRetainedReadmissionStage.CHALLENGE_REVIEW)
                                        Button(onClick = { controller.respondRetainedReadmission(selected.reviewId) }, enabled = enabled,
                                            modifier = Modifier.fillMaxWidth().touchTarget()) { Text(posText(Res.string.pos_setup_confirm_and_prove_this_device_en, Res.string.pos_setup_confirm_and_prove_this_device_ar)) }
                                    if (selected.stage in setOf(LocalSetupRetainedReadmissionStage.POSSESSION_READY,
                                            LocalSetupRetainedReadmissionStage.MASTER_REVIEW, LocalSetupRetainedReadmissionStage.VERIFIED))
                                        OutlinedButton(onClick = { controller.exportRetainedReadmissionPossession(selected.reviewId) }, enabled = enabled,
                                            modifier = Modifier.fillMaxWidth().touchTarget()) { Text(posText(Res.string.pos_setup_export_response_to_master_en, Res.string.pos_setup_export_response_to_master_ar)) }
                                    if (selected.stage == LocalSetupRetainedReadmissionStage.POSSESSION_READY)
                                        OutlinedButton(onClick = { controller.importRetainedReadmissionDocument(selected.reviewId, LocalSetupPairingDocumentKind.APPROVED_MASTER) },
                                            enabled = enabled, modifier = Modifier.fillMaxWidth().touchTarget()) { Text(posText(Res.string.pos_setup_import_new_approval_en, Res.string.pos_setup_import_new_approval_ar)) }
                                    if (selected.stage == LocalSetupRetainedReadmissionStage.MASTER_REVIEW)
                                        Button(onClick = { controller.verifyRetainedReadmission(selected.reviewId) }, enabled = enabled,
                                            modifier = Modifier.fillMaxWidth().touchTarget()) { Text(posText(Res.string.pos_setup_verify_and_retain_approval_en, Res.string.pos_setup_verify_and_retain_approval_ar)) }
                                    OutlinedButton(onClick = { controller.recoverRetainedReadmission(selected.reviewId) }, enabled = enabled,
                                        modifier = Modifier.fillMaxWidth().touchTarget()) { Text(posText(Res.string.pos_setup_read_this_original_again_en, Res.string.pos_setup_read_this_original_again_ar)) }
                                    if (selected.stage == LocalSetupRetainedReadmissionStage.VERIFIED)
                                        Button(onClick = { controller.finishRetainedReadmission(selected.reviewId) }, enabled = enabled,
                                            modifier = Modifier.fillMaxWidth().touchTarget()) { Text(posText(Res.string.pos_setup_return_to_connection_and_login_en, Res.string.pos_setup_return_to_connection_and_login_ar)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
