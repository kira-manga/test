package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import com.ukkera.pos.app.ui.CardHeading
import com.ukkera.pos.app.ui.ExpandableDetailsSection
import com.ukkera.pos.app.ui.Glyph
import com.ukkera.pos.app.ui.PosCard
import com.ukkera.pos.app.ui.PosInfoDetailsButton
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.PosSecondaryButton
import com.ukkera.pos.app.ui.PosTechnicalDetailEntry
import com.ukkera.pos.app.ui.PosWizardStepper
import com.ukkera.pos.app.ui.StatusPill
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.CanvasBg
import com.ukkera.pos.app.ui.GrantDetails
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.Notice
import com.ukkera.pos.app.ui.PosTestTags
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.app.ui.ReviewField
import com.ukkera.pos.app.ui.ScopeDetails
import com.ukkera.pos.app.ui.SectionHeading
import com.ukkera.pos.app.ui.localProblem
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText

private val ENROLLMENT_CAUTION_STAGES = setOf(
    LocalSetupEmployeeEnrollmentStage.APPROVAL_UNRESOLVED,
    LocalSetupEmployeeEnrollmentStage.ENROLLMENT_UNRESOLVED,
    LocalSetupEmployeeEnrollmentStage.JOURNAL_UNRESOLVED,
    LocalSetupEmployeeEnrollmentStage.ORIGINAL_UNRESOLVED,
    LocalSetupEmployeeEnrollmentStage.REJECTED,
)

/** Real setup owner only. Secrets are visible unsaved input, then transferred as scrubbed arrays. */
@Composable
internal fun LocalSetupEmployeeEnrollmentScreen(controller: LocalSetupController, view: LocalSetupView,
    language: AppLanguage, onLanguageChange: (AppLanguage) -> Unit, modifier: Modifier,
    onBack: (() -> Unit)?, currency: Currency = Currency.EGP,
    autoBeginNew: Boolean = false, onAutoBeginConsumed: () -> Unit = {}) {
    val selected = view.employeeEnrollment
    val requested = selected?.requested
    val enabled = view.work == null && view.localClientConnected
    var saving by remember(controller, selected?.originalRequestId) { mutableStateOf<DomainId?>(null) }
    var journalRequested by remember(controller, selected?.originalRequestId) { mutableStateOf(false) }
    LaunchedEffect(autoBeginNew, view.work, selected, view.employeeEnrollments, enabled) {
        if (!autoBeginNew) return@LaunchedEffect
        if (selected != null) {
            onAutoBeginConsumed()
            return@LaunchedEffect
        }
        val originals = view.employeeEnrollments
        if (enabled && originals != null) {
            onAutoBeginConsumed()
            if (originals.newDefinitionAvailable) {
                controller.beginEmployeeEnrollment()
            }
        }
    }
    LaunchedEffect(controller, view) {
        if (!enabled || selected == null || selected.originalRequestId != saving || controller.state.value != view) {
            return@LaunchedEffect
        }
        when {
            view.problem != null -> saving = null
            selected.stage == LocalSetupEmployeeEnrollmentStage.ACCOUNT_CREATED &&
                selected.firstJournalEnrollmentAvailable && !journalRequested -> {
                journalRequested = true
                controller.enrollEmployeeIntentJournal(selected.reviewId)
            }
            selected.stage == LocalSetupEmployeeEnrollmentStage.JOURNAL_OPENED && journalRequested -> {
                saving = null
                controller.finishEmployeeEnrollment(selected.reviewId)
            }
            else -> saving = null
        }
    }
    CompositionLocalProvider(LocalAppLanguage provides language, LocalLayoutDirection provides language.direction) {
        PosTheme {
            Surface(modifier.fillMaxSize().testTag(PosTestTags.ENROLLMENT_SCREEN), color = CanvasBg) {
                Column(Modifier.fillMaxSize()) {
                    val enrollmentBack: (() -> Unit)? = when {
                        selected == null && enabled -> controller::closeEmployeeEnrollment
                        selected != null && enabled && selected.stage in setOf(
                            LocalSetupEmployeeEnrollmentStage.JOURNAL_OPENED,
                            LocalSetupEmployeeEnrollmentStage.REJECTED,
                        ) -> ({ controller.finishEmployeeEnrollment(selected.reviewId) })
                        selected != null && enabled -> controller::closeEmployeeEnrollment
                        else -> onBack
                    }
                    val lockEnrollmentBack = enrollmentBack === onBack
                    SetupToolbar(
                        controller = controller,
                        language = language,
                        change = onLanguageChange,
                        back = enrollmentBack,
                        title = posText(Res.string.pos_setup_add_employee_en, Res.string.pos_setup_add_employee_ar),
                        lockOnBack = lockEnrollmentBack,
                    )
                    Box(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().imePadding(), contentAlignment = androidx.compose.ui.Alignment.TopCenter) {
                        LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    LocalSetupCompositionNotice(controller)
                                    if (selected != null) {
                                        val wizardStep = when (selected.stage) {
                                            LocalSetupEmployeeEnrollmentStage.DEFINITION -> 0
                                            LocalSetupEmployeeEnrollmentStage.REVIEW,
                                            LocalSetupEmployeeEnrollmentStage.APPROVAL_UNRESOLVED,
                                            -> 1
                                            LocalSetupEmployeeEnrollmentStage.APPROVED,
                                            LocalSetupEmployeeEnrollmentStage.ENROLLMENT_UNRESOLVED,
                                            -> 2
                                            LocalSetupEmployeeEnrollmentStage.ACCOUNT_CREATED,
                                            LocalSetupEmployeeEnrollmentStage.JOURNAL_UNRESOLVED,
                                            LocalSetupEmployeeEnrollmentStage.JOURNAL_OPENED,
                                            LocalSetupEmployeeEnrollmentStage.ORIGINAL_UNRESOLVED,
                                            LocalSetupEmployeeEnrollmentStage.REJECTED,
                                            -> 3
                                        }
                                        PosWizardStepper(
                                            steps = listOf(
                                                posText(Res.string.pos_w17_stp_step_details_en, Res.string.pos_w17_stp_step_details_ar),
                                                posText(Res.string.pos_w17_stp_step_approve_en, Res.string.pos_w17_stp_step_approve_ar),
                                                posText(Res.string.pos_w17_stp_step_password_en, Res.string.pos_w17_stp_step_password_ar),
                                                posText(Res.string.pos_w17_stp_step_finish_en, Res.string.pos_w17_stp_step_finish_ar),
                                            ),
                                            currentStepIndex = wizardStep,
                                        )
                                    }
                                    if (view.work != null) CircularProgressIndicator()
                                    view.problem?.let { Notice(problemText(it), caution = true, code = "POS-SET-016", screen = "setup.employee.enrollment.screen") }
                                    if (selected == null) {
                                        val originals = view.employeeEnrollments
                                        if (autoBeginNew && originals?.newDefinitionAvailable != false) {
                                            Box(
                                                modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                CircularProgressIndicator()
                                            }
                                        } else {
                                            PosCard {
                                                if (originals?.newDefinitionAvailable == true) {
                                                    PosPrimaryButton(
                                                        text = posText(Res.string.pos_setup_add_employee_b39b51_en, Res.string.pos_setup_add_employee_b39b51_ar),
                                                        onClick = controller::beginEmployeeEnrollment,
                                                        enabled = enabled,
                                                        glyph = Glyph.PERSON,
                                                        modifier = Modifier.fillMaxWidth().testTag(PosTestTags.ENROLLMENT_SUBMIT_BUTTON),
                                                    )
                                                } else {
                                                    Notice(posText(Res.string.pos_setup_inspect_the_unfinished_original_befo_en, Res.string.pos_setup_inspect_the_unfinished_original_befo_ar), caution = true, code = "POS-SET-015", screen = "setup.employee.enrollment.screen")
                                                }
                                            }
                                            SectionHeading(posText(Res.string.pos_setup_previous_requests_en, Res.string.pos_setup_previous_requests_ar))
                                        }
                                    } else {
                                        val sortedAdmittedDevices = remember(selected.admittedDeviceIds) {
                                            selected.admittedDeviceIds.sortedBy { it.value }.joinToString("\n") { it.value }
                                        }
                                        val selectedTechnicalEntries = buildList {
                                            add(PosTechnicalDetailEntry(posText(Res.string.pos_workflow_organization_scope_en, Res.string.pos_workflow_organization_scope_ar), selected.scope.organizationId.value))
                                            add(PosTechnicalDetailEntry(posText(Res.string.pos_workflow_company_scope_en, Res.string.pos_workflow_company_scope_ar), selected.scope.companyId.value))
                                            add(
                                                PosTechnicalDetailEntry(
                                                    posText(Res.string.pos_workflow_branch_scope_en, Res.string.pos_workflow_branch_scope_ar),
                                                    (selected.scope as? BranchScope)?.branchId?.value
                                                        ?: posText(Res.string.pos_workflow_company_scope_en, Res.string.pos_workflow_company_scope_ar),
                                                ),
                                            )
                                            add(PosTechnicalDetailEntry(posText(Res.string.pos_admin_original_request_en, Res.string.pos_admin_original_request_ar), selected.originalRequestId.value))
                                            selected.originalActionId?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_original_head_approval_action_en, Res.string.pos_setup_original_head_approval_action_ar), it.value)) }
                                            add(PosTechnicalDetailEntry(posText(Res.string.pos_admin_employee_id_en, Res.string.pos_admin_employee_id_ar), selected.actorId.value))
                                            add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_employee_s_admitted_devices_en, Res.string.pos_setup_employee_s_admitted_devices_ar), sortedAdmittedDevices))
                                            if (requested != null) {
                                                selected.headLogin?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_exact_company_head_login_en, Res.string.pos_setup_exact_company_head_login_ar), it)) }
                                                selected.rootFingerprint?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_company_root_fingerprint_en, Res.string.pos_setup_company_root_fingerprint_ar), it)) }
                                                add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_complete_definition_digest_en, Res.string.pos_setup_complete_definition_digest_ar), requested.definitionDigest.value))
                                                add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_exact_account_request_digest_en, Res.string.pos_setup_exact_account_request_digest_ar), requested.request.contentDigest.value))
                                            }
                                        }
                                        PosCard {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                CardHeading(
                                                    title = requested?.definition?.login?.value
                                                        ?: posText(Res.string.pos_setup_add_employee_en, Res.string.pos_setup_add_employee_ar),
                                                    modifier = Modifier.weight(1f),
                                                )
                                                StatusPill(
                                                    text = if (selected.stage == LocalSetupEmployeeEnrollmentStage.JOURNAL_OPENED) {
                                                        posText(Res.string.pos_w12_b6_adm_step_done_en, Res.string.pos_w12_b6_adm_step_done_ar)
                                                    } else {
                                                        posText(Res.string.pos_w12_b6_adm_step_pending_en, Res.string.pos_w12_b6_adm_step_pending_ar)
                                                    },
                                                    caution = selected.stage in ENROLLMENT_CAUTION_STAGES,
                                                    info = selected.stage !in ENROLLMENT_CAUTION_STAGES && selected.stage != LocalSetupEmployeeEnrollmentStage.JOURNAL_OPENED,
                                                )
                                                PosInfoDetailsButton(
                                                    title = posText(Res.string.pos_w18_stp_enrollment_details_title_en, Res.string.pos_w18_stp_enrollment_details_title_ar),
                                                    subtitle = posText(Res.string.pos_w17_stp_security_details_sub_en, Res.string.pos_w17_stp_security_details_sub_ar),
                                                    entries = selectedTechnicalEntries,
                                                    closeLabel = posText(Res.string.pos_w18_stp_details_close_en, Res.string.pos_w18_stp_details_close_ar),
                                                    copyLabel = posText(Res.string.pos_w18_stp_details_copy_en, Res.string.pos_w18_stp_details_copy_ar),
                                                    copiedLabel = posText(Res.string.pos_w18_stp_details_copied_en, Res.string.pos_w18_stp_details_copied_ar),
                                                    extraContent = requested?.let { req ->
                                                        { LocalSetupAccountIdentityReview(req.definition) }
                                                    },
                                                )
                                            }
                                            Notice(employeeStageText(selected.stage), caution = selected.stage in ENROLLMENT_CAUTION_STAGES, code = "POS-SET-014", screen = "setup.employee.enrollment.screen")
                                            selected.serviceProblem?.let { Notice(localProblem(it), caution = true, code = "POS-SET-013", screen = "setup.employee.enrollment.screen") }
                                            if (requested != null) {
                                                BoxWithConstraints(Modifier.fillMaxWidth()) {
                                                    if (maxWidth >= 560.dp) {
                                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                                            selected.companyName?.let {
                                                                Box(Modifier.weight(1f)) {
                                                                    ReviewField(posText(Res.string.pos_w17_stp_summary_store_en, Res.string.pos_w17_stp_summary_store_ar), it, code = false)
                                                                }
                                                            }
                                                            selected.headName?.let {
                                                                Box(Modifier.weight(1f)) {
                                                                    ReviewField(posText(Res.string.pos_w17_stp_summary_owner_en, Res.string.pos_w17_stp_summary_owner_ar), it, code = false)
                                                                }
                                                            }
                                                        }
                                                    } else {
                                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                            selected.companyName?.let { ReviewField(posText(Res.string.pos_w17_stp_summary_store_en, Res.string.pos_w17_stp_summary_store_ar), it, code = false) }
                                                            selected.headName?.let { ReviewField(posText(Res.string.pos_w17_stp_summary_owner_en, Res.string.pos_w17_stp_summary_owner_ar), it, code = false) }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        if (selected.stage == LocalSetupEmployeeEnrollmentStage.DEFINITION) {
                                            val currentLanguage = LocalAppLanguage.current
                                            val newEmployeeLabel = posText(Res.string.pos_w18_stp_this_employee_en, Res.string.pos_w18_stp_this_employee_ar)
                                            val previousEmployeeTargets = view.employeeEnrollments?.originals.orEmpty().mapIndexed { idx, ref ->
                                                ref.actorId to posText(
                                                    Res.string.pos_w18_stp_employee_numbered_en,
                                                    Res.string.pos_w18_stp_employee_numbered_ar,
                                                    currentLanguage.digits((idx + 1).toString()),
                                                )
                                            }
                                            val distinctDeviceIds = remember(selected.admittedDeviceIds, view.deviceAdmissions) {
                                                (selected.admittedDeviceIds.sortedBy { it.value } +
                                                    view.deviceAdmissions?.originals.orEmpty().map { it.deviceId }).distinct()
                                            }
                                            val deviceTargets = distinctDeviceIds.mapIndexed { idx, deviceId ->
                                                deviceId to posText(
                                                    Res.string.pos_w18_stp_device_numbered_en,
                                                    Res.string.pos_w18_stp_device_numbered_ar,
                                                    currentLanguage.digits((idx + 1).toString()),
                                                )
                                            }
                                            val enrollmentTargets = remember(selected.actorId, newEmployeeLabel, previousEmployeeTargets, deviceTargets) {
                                                buildList {
                                                    add(selected.actorId to newEmployeeLabel)
                                                    addAll(previousEmployeeTargets)
                                                    addAll(deviceTargets)
                                                }.distinctBy { it.first }
                                            }
                                            PosCard {
                                                Notice(posText(Res.string.pos_setup_no_grants_are_preselected_choose_thi_en, Res.string.pos_setup_no_grants_are_preselected_choose_thi_ar), info = true)
                                                LocalSetupAccountDefinitionInputs(
                                                    scope = selected.scope,
                                                    actorId = selected.actorId,
                                                    admittedDeviceIds = selected.admittedDeviceIds,
                                                    enabled = enabled,
                                                    currency = currency,
                                                    targetChoices = enrollmentTargets,
                                                    prepare = controller::prepareEmployeeEnrollment,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (selected == null && !(autoBeginNew && view.employeeEnrollments?.newDefinitionAvailable != false)) itemsIndexed(
                                view.employeeEnrollments?.originals.orEmpty(),
                                key = { _, orig -> orig.originalRequestId.value },
                                contentType = { _, _ -> "enrollment-original" },
                            ) { idx, original ->
                                PosCard {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        CardHeading(
                                            posText(
                                                Res.string.pos_w17_stp_enrollment_card_title_en,
                                                Res.string.pos_w17_stp_enrollment_card_title_ar,
                                                LocalAppLanguage.current.digits((idx + 1).toString()),
                                            ),
                                            modifier = Modifier.weight(1f),
                                        )
                                        PosInfoDetailsButton(
                                            title = posText(Res.string.pos_w18_stp_enrollment_details_title_en, Res.string.pos_w18_stp_enrollment_details_title_ar),
                                            entries = listOf(
                                                PosTechnicalDetailEntry(posText(Res.string.pos_admin_original_request_en, Res.string.pos_admin_original_request_ar), original.originalRequestId.value),
                                                PosTechnicalDetailEntry(posText(Res.string.pos_admin_employee_id_en, Res.string.pos_admin_employee_id_ar), original.actorId.value),
                                            ),
                                            closeLabel = posText(Res.string.pos_w18_stp_details_close_en, Res.string.pos_w18_stp_details_close_ar),
                                            copyLabel = posText(Res.string.pos_w18_stp_details_copy_en, Res.string.pos_w18_stp_details_copy_ar),
                                            copiedLabel = posText(Res.string.pos_w18_stp_details_copied_en, Res.string.pos_w18_stp_details_copied_ar),
                                        )
                                    }
                                    PosSecondaryButton(
                                        text = posText(Res.string.pos_setup_inspect_this_original_en, Res.string.pos_setup_inspect_this_original_ar),
                                        onClick = { controller.inspectEmployeeEnrollment(original.originalRequestId) },
                                        enabled = enabled,
                                        glyph = Glyph.CHEVRON_RIGHT,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    if (requested != null) ExpandableDetailsSection(posText(Res.string.pos_setup_permissions_and_devices_en, Res.string.pos_setup_permissions_and_devices_ar)) {
                                        requested.definition.policy.grants.forEachIndexed { index, grant ->
                                            GrantDetails(index, grant, humanLabels = view.quickOwnerCustodyAvailable)
                                        }
                                        LocalSetupAccountConfigurationReview(requested.definition)
                                        SectionHeading(posText(Res.string.pos_setup_existing_device_admissions_in_this_d_en, Res.string.pos_setup_existing_device_admissions_in_this_d_ar))
                                        requested.admissions.forEach { admission ->
                                            val sortedCapabilities = remember(admission.capabilities) {
                                                admission.capabilities.sorted().joinToString("\n")
                                            }
                                            ScopeDetails(admission.scope)
                                            ReviewField(posText(Res.string.pos_admin_device_en, Res.string.pos_admin_device_ar), admission.deviceId.value)
                                            ReviewField(posText(Res.string.pos_admin_admission_revision_en, Res.string.pos_admin_admission_revision_ar), admission.revision.value.toString())
                                            ReviewField(posText(Res.string.pos_admin_admitted_en, Res.string.pos_admin_admitted_ar), if (admission.admitted) posText(Res.string.pos_admin_yes_en, Res.string.pos_admin_yes_ar) else posText(Res.string.pos_admin_no_en, Res.string.pos_admin_no_ar), code = false)
                                            ReviewField(posText(Res.string.pos_admin_public_key_identifier_en, Res.string.pos_admin_public_key_identifier_ar), admission.publicKeyIdentifier ?: posText(Res.string.pos_admin_absent_en, Res.string.pos_admin_absent_ar))
                                            ReviewField(posText(Res.string.pos_admin_public_fingerprint_en, Res.string.pos_admin_public_fingerprint_ar), admission.publicFingerprint ?: posText(Res.string.pos_admin_absent_a50ad9_en, Res.string.pos_admin_absent_a50ad9_ar))
                                            ReviewField(posText(Res.string.pos_admin_declared_capability_codes_en, Res.string.pos_admin_declared_capability_codes_ar), sortedCapabilities.ifEmpty { posText(Res.string.pos_admin_none_en, Res.string.pos_admin_none_ar) })
                                        }
                                    }
                                    if (selected != null) when (selected.stage) {
                                        LocalSetupEmployeeEnrollmentStage.REVIEW -> PosCard {
                                            EmployeeHeadApproval(
                                                review = selected,
                                                enabled = enabled,
                                                useOneClickCustody = view.quickOwnerCustodyAvailable,
                                                approve = controller::approveEmployeeEnrollment,
                                                approveWithCustody = controller::approveEmployeeEnrollmentWithCustody,
                                            )
                                        }
                                        LocalSetupEmployeeEnrollmentStage.APPROVED -> PosCard {
                                            EmployeePasswordSubmission(selected, enabled && saving == null) { id, password ->
                                                saving = selected.originalRequestId
                                                controller.enrollApprovedEmployee(id, password)
                                            }
                                        }
                                        LocalSetupEmployeeEnrollmentStage.ACCOUNT_CREATED, LocalSetupEmployeeEnrollmentStage.JOURNAL_UNRESOLVED ->
                                            if (saving == null) ExpandableDetailsSection(posText(Res.string.pos_setup_account_recovery_en, Res.string.pos_setup_account_recovery_ar), initiallyExpanded = true) {
                                                if (selected.firstJournalEnrollmentAvailable) {
                                                    PosPrimaryButton(
                                                        text = posText(Res.string.pos_setup_create_this_employee_s_private_work_en, Res.string.pos_setup_create_this_employee_s_private_work_ar),
                                                        onClick = { controller.enrollEmployeeIntentJournal(selected.reviewId) },
                                                        enabled = enabled,
                                                        modifier = Modifier.fillMaxWidth(),
                                                    )
                                                }
                                                PosSecondaryButton(
                                                    text = posText(Res.string.pos_setup_reopen_this_employee_s_existing_jour_en, Res.string.pos_setup_reopen_this_employee_s_existing_jour_ar),
                                                    onClick = { controller.reopenEmployeeIntentJournal(selected.reviewId) },
                                                    enabled = enabled,
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                                PosSecondaryButton(
                                                    text = posText(Res.string.pos_setup_recover_an_interrupted_write_in_this_en, Res.string.pos_setup_recover_an_interrupted_write_in_this_ar),
                                                    onClick = { controller.recoverEmployeeIntentJournalWrites(selected.reviewId) },
                                                    enabled = enabled,
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                            }
                                        LocalSetupEmployeeEnrollmentStage.REJECTED -> PosSecondaryButton(
                                            text = posText(Res.string.pos_setup_acknowledge_this_rejected_original_en, Res.string.pos_setup_acknowledge_this_rejected_original_ar),
                                            onClick = { controller.finishEmployeeEnrollment(selected.reviewId) },
                                            enabled = enabled,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        LocalSetupEmployeeEnrollmentStage.JOURNAL_OPENED -> if (saving == null) PosPrimaryButton(
                                            text = posText(Res.string.pos_setup_finish_enrollment_employee_signs_in_en, Res.string.pos_setup_finish_enrollment_employee_signs_in_ar),
                                            onClick = { controller.finishEmployeeEnrollment(selected.reviewId) },
                                            enabled = enabled,
                                            glyph = Glyph.CHECK_CIRCLE,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        else -> Unit
                                    }
                                    if (selected != null && selected.stage in setOf(
                                            LocalSetupEmployeeEnrollmentStage.APPROVAL_UNRESOLVED,
                                            LocalSetupEmployeeEnrollmentStage.ENROLLMENT_UNRESOLVED,
                                            LocalSetupEmployeeEnrollmentStage.JOURNAL_UNRESOLVED,
                                            LocalSetupEmployeeEnrollmentStage.ORIGINAL_UNRESOLVED,
                                        )
                                    ) {
                                        PosSecondaryButton(
                                            text = posText(Res.string.pos_setup_inspect_recover_only_this_original_en, Res.string.pos_setup_inspect_recover_only_this_original_ar),
                                            onClick = { controller.inspectEmployeeEnrollment(selected.originalRequestId) },
                                            enabled = enabled,
                                            glyph = Glyph.REFRESH,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                    if (selected != null) {
                                        PosSecondaryButton(
                                            text = posText(Res.string.pos_setup_return_to_local_setup_en, Res.string.pos_setup_return_to_local_setup_ar),
                                            onClick = controller::closeEmployeeEnrollment,
                                            enabled = view.work == null,
                                            glyph = Glyph.BACK,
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

@Composable
private fun EmployeeHeadApproval(
    review: LocalSetupEmployeeEnrollmentView,
    enabled: Boolean,
    useOneClickCustody: Boolean,
    approve: (DomainId, CharArray) -> Unit,
    approveWithCustody: (DomainId) -> Unit,
) {
    var secret by remember(review.reviewId) { mutableStateOf("") }
    var consent by remember(review.reviewId) { mutableStateOf(false) }
    DisposableEffect(review.reviewId, enabled) { onDispose { secret = ""; consent = false } }
    if (!useOneClickCustody) {
        SetupSecret(secret, { secret = it; consent = false }, posText(Res.string.pos_admin_company_head_password_en, Res.string.pos_admin_company_head_password_ar),
            enabled, error = passwordError(secret))
    }
    Consent(posText(Res.string.pos_setup_i_reviewed_the_permissions_and_limit_en, Res.string.pos_setup_i_reviewed_the_permissions_and_limit_ar), consent, enabled) { consent = it }
    PosPrimaryButton(
        text = posText(Res.string.pos_setup_approve_employee_en, Res.string.pos_setup_approve_employee_ar),
        onClick = {
            if (useOneClickCustody) {
                secret = ""; consent = false
                approveWithCustody(review.reviewId)
            } else {
                val owned = secret.toCharArray()
                secret = ""; consent = false
                try { approve(review.reviewId, owned) } finally { owned.fill('\u0000') }
            }
        },
        enabled = enabled && consent && (useOneClickCustody || secret.length in 12..256),
        glyph = Glyph.CHECK,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun EmployeePasswordSubmission(review: LocalSetupEmployeeEnrollmentView, enabled: Boolean,
    enroll: (DomainId, CharArray) -> Unit) {
    var password by remember(review.reviewId) { mutableStateOf("") }
    var confirmation by remember(review.reviewId) { mutableStateOf("") }
    var consent by remember(review.reviewId) { mutableStateOf(false) }
    DisposableEffect(review.reviewId, enabled) { onDispose { password = ""; confirmation = ""; consent = false } }
    SetupSecret(password, { password = it; consent = false }, posText(Res.string.pos_setup_new_employee_password_en, Res.string.pos_setup_new_employee_password_ar), enabled, error = passwordError(password, 4))
    SetupSecret(confirmation, { confirmation = it; consent = false }, posText(Res.string.pos_setup_confirm_employee_password_en, Res.string.pos_setup_confirm_employee_password_ar), enabled,
        error = if (confirmation.isNotEmpty() && password != confirmation) posText(Res.string.pos_setup_passwords_must_match_en, Res.string.pos_setup_passwords_must_match_ar) else null)
    Consent(posText(Res.string.pos_setup_create_this_account_and_prepare_it_f_en, Res.string.pos_setup_create_this_account_and_prepare_it_f_ar),
        consent, enabled) { consent = it }
    PosPrimaryButton(
        text = posText(Res.string.pos_setup_save_employee_en, Res.string.pos_setup_save_employee_ar),
        onClick = {
            val owned = password.toCharArray()
            password = ""; confirmation = ""; consent = false
            try { enroll(review.reviewId, owned) } finally { owned.fill('\u0000') }
        },
        enabled = enabled && consent && password.length in 4..256 && password == confirmation,
        glyph = Glyph.CHECK_CIRCLE,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun employeeStageText(stage: LocalSetupEmployeeEnrollmentStage): String = when (stage) {
    LocalSetupEmployeeEnrollmentStage.DEFINITION -> posText(Res.string.pos_setup_define_the_new_employee_using_the_re_en, Res.string.pos_setup_define_the_new_employee_using_the_re_ar)
    LocalSetupEmployeeEnrollmentStage.REVIEW -> posText(Res.string.pos_setup_the_original_complete_definition_is_en, Res.string.pos_setup_the_original_complete_definition_is_ar)
    LocalSetupEmployeeEnrollmentStage.APPROVAL_UNRESOLVED -> posText(Res.string.pos_setup_head_approval_is_uncertain_inspect_t_en, Res.string.pos_setup_head_approval_is_uncertain_inspect_t_ar)
    LocalSetupEmployeeEnrollmentStage.APPROVED -> posText(Res.string.pos_setup_the_original_head_approval_is_verifi_en, Res.string.pos_setup_the_original_head_approval_is_verifi_ar)
    LocalSetupEmployeeEnrollmentStage.ENROLLMENT_UNRESOLVED -> posText(Res.string.pos_setup_account_creation_is_uncertain_lookup_en, Res.string.pos_setup_account_creation_is_uncertain_lookup_ar)
    LocalSetupEmployeeEnrollmentStage.ACCOUNT_CREATED -> posText(Res.string.pos_setup_the_original_account_is_created_open_en, Res.string.pos_setup_the_original_account_is_created_open_ar)
    LocalSetupEmployeeEnrollmentStage.JOURNAL_UNRESOLVED -> posText(Res.string.pos_setup_employee_journal_acquisition_did_not_en, Res.string.pos_setup_employee_journal_acquisition_did_not_ar)
    LocalSetupEmployeeEnrollmentStage.JOURNAL_OPENED -> posText(Res.string.pos_setup_this_employee_s_private_journal_is_o_en, Res.string.pos_setup_this_employee_s_private_journal_is_o_ar)
    LocalSetupEmployeeEnrollmentStage.ORIGINAL_UNRESOLVED -> posText(Res.string.pos_setup_the_exact_original_could_not_be_veri_en, Res.string.pos_setup_the_exact_original_could_not_be_veri_ar)
    LocalSetupEmployeeEnrollmentStage.REJECTED -> posText(Res.string.pos_setup_the_original_enrollment_was_rejected_en, Res.string.pos_setup_the_original_enrollment_was_rejected_ar)
}
