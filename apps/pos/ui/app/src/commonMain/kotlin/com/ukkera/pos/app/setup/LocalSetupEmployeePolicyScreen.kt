package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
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
import com.ukkera.pos.app.ui.PosBackHandler
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.CanvasBg
import com.ukkera.pos.app.ui.CardHeading
import com.ukkera.pos.app.ui.ExpandableDetailsSection
import com.ukkera.pos.app.ui.Glyph
import com.ukkera.pos.app.ui.GrantDetails
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.Notice
import com.ukkera.pos.app.ui.PosCard
import com.ukkera.pos.app.ui.PosInfoDetailsButton
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.PosSecondaryButton
import com.ukkera.pos.app.ui.PosTechnicalDetailEntry
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.app.ui.PosWizardStepper
import com.ukkera.pos.app.ui.ReviewField
import com.ukkera.pos.app.ui.ScopeDetails
import com.ukkera.pos.app.ui.SectionHeading
import com.ukkera.pos.app.ui.StatusPill
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalEmployeePolicyActivationPhase
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText
import com.ukkera.pos.types.Currency

/** Complete policy DATA and explicit separate decisions; authority remains on the native Master. */
@Composable
internal fun LocalSetupEmployeePolicyScreen(controller: LocalSetupController, view: LocalSetupView,
    language: AppLanguage, onLanguageChange: (AppLanguage) -> Unit, modifier: Modifier, onBack: (() -> Unit)?,
    employeePolicyTarget: LocalSetupEmployeePolicyTarget? = null, onEmployeePolicyTargetCleared: (() -> Unit)? = null,
    currency: Currency = Currency.EGP) {
    val selected = view.employeePolicy
    val policy = selected?.requested?.nextPolicy ?: selected?.submittedPolicy
    val enabled = view.work == null && view.localClientConnected
    val policyBack: (() -> Unit)? = when {
        selected != null && enabled && selected.stage in setOf(
            LocalSetupEmployeePolicyStage.DEFINITION,
            LocalSetupEmployeePolicyStage.APPLIED,
            LocalSetupEmployeePolicyStage.NOT_RECORDED,
        ) -> ({ controller.finishEmployeePolicy(selected.reviewId) })
        selected == null && enabled -> controller::closeEmployeePolicies
        else -> onBack
    }
    CompositionLocalProvider(LocalAppLanguage provides language, LocalLayoutDirection provides language.direction) {
        PosTheme {
            Surface(modifier.fillMaxSize(), color = CanvasBg) {
                PosBackHandler(policyBack?.let { action ->
                    { if (action === onBack) controller.lockPresentation(); action() }
                })
                val listState = rememberLazyListState()
                val showPinnedToolbar by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
                Column(modifier = Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
                    if (showPinnedToolbar) {
                        Surface(Modifier.fillMaxWidth(), color = CanvasBg) {
                            SetupToolbar(
                                controller = controller,
                                language = language,
                                change = onLanguageChange,
                                back = policyBack,
                                title = posText(Res.string.pos_setup_staff_permissions_en, Res.string.pos_setup_staff_permissions_ar),
                                lockOnBack = policyBack === onBack,
                                registerBackHandler = false,
                            )
                        }
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                    item(key = "policy-toolbar", contentType = "toolbar") {
                        Surface(Modifier.fillMaxWidth(), color = CanvasBg) {
                            SetupToolbar(
                                controller = controller,
                                language = language,
                                change = onLanguageChange,
                                back = policyBack,
                                title = posText(Res.string.pos_setup_staff_permissions_en, Res.string.pos_setup_staff_permissions_ar),
                                lockOnBack = policyBack === onBack,
                                registerBackHandler = false,
                            )
                        }
                    }
                    item {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                            Column(
                                Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                            LocalSetupCompositionNotice(controller)
                    view.work?.let {
                        CircularProgressIndicator()
                        Text(workText(it), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                    view.problem?.let { Notice(problemText(it), caution = true,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, code = "POS-SET-023", screen = "setup.employee.policy.screen") }
                    if (selected == null) LocalSetupEmployeePolicySelection(employeePolicyTarget, enabled, controller,
                        onEmployeePolicyTargetCleared)
                    if (selected == null) {
                        PosCard {
                            if (view.employeePolicies?.newDefinitionAvailable == true) {
                                PosPrimaryButton(
                                    text = posText(Res.string.pos_setup_change_permissions_en, Res.string.pos_setup_change_permissions_ar),
                                    onClick = controller::beginEmployeePolicy,
                                    enabled = enabled,
                                    glyph = Glyph.SHIELD,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                Notice(posText(Res.string.pos_setup_inspect_the_retained_unfinished_orig_en, Res.string.pos_setup_inspect_the_retained_unfinished_orig_ar), caution = true, code = "POS-SET-022", screen = "setup.employee.policy.screen")
                            }
                        }
                        SectionHeading(posText(Res.string.pos_setup_previous_requests_en, Res.string.pos_setup_previous_requests_ar))
                    } else {
                        val policyWizardStep = when (selected.stage) {
                            LocalSetupEmployeePolicyStage.DEFINITION,
                            LocalSetupEmployeePolicyStage.PREPARATION_UNRESOLVED,
                            -> 0
                            LocalSetupEmployeePolicyStage.REVIEW,
                            LocalSetupEmployeePolicyStage.APPROVAL_UNRESOLVED,
                            -> 1
                            LocalSetupEmployeePolicyStage.APPROVED,
                            LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED,
                            -> 2
                            LocalSetupEmployeePolicyStage.APPLIED,
                            LocalSetupEmployeePolicyStage.NOT_RECORDED,
                            LocalSetupEmployeePolicyStage.ORIGINAL_UNRESOLVED,
                            -> 3
                        }
                        PosWizardStepper(
                            steps = listOf(
                                posText(Res.string.pos_w17_stp_step_details_en, Res.string.pos_w17_stp_step_details_ar),
                                posText(Res.string.pos_w17_stp_step_review_en, Res.string.pos_w17_stp_step_review_ar),
                                posText(Res.string.pos_w17_stp_step_approve_en, Res.string.pos_w17_stp_step_approve_ar),
                                posText(Res.string.pos_w17_stp_step_finish_en, Res.string.pos_w17_stp_step_finish_ar),
                            ),
                            currentStepIndex = policyWizardStep,
                        )
                        val policyCautionStage = selected.stage in setOf(
                            LocalSetupEmployeePolicyStage.PREPARATION_UNRESOLVED,
                            LocalSetupEmployeePolicyStage.APPROVAL_UNRESOLVED,
                            LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED,
                            LocalSetupEmployeePolicyStage.ORIGINAL_UNRESOLVED,
                        )
                        PosCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CardHeading(
                                    title = posText(Res.string.pos_setup_staff_permissions_en, Res.string.pos_setup_staff_permissions_ar),
                                    modifier = Modifier.weight(1f),
                                )
                                selected.nativePhase?.let { phase ->
                                    StatusPill(
                                        text = policyNativePhaseText(phase),
                                        caution = policyCautionStage,
                                        info = !policyCautionStage && selected.stage != LocalSetupEmployeePolicyStage.APPLIED,
                                    )
                                }
                                if (view.quickOwnerCustodyAvailable) {
                                    val selectedPolicyEntries = buildList {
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
                                        selected.originalActionId?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_original_policy_approval_action_en, Res.string.pos_setup_original_policy_approval_action_ar), it.value)) }
                                        selected.actorId?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_exact_employee_id_en, Res.string.pos_setup_exact_employee_id_ar), it.value)) }
                                        selected.nativePhase?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_retained_original_phase_en, Res.string.pos_setup_retained_original_phase_ar), policyNativePhaseText(it), monospace = false)) }
                                        selected.eventId?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_recorded_original_activation_event_en, Res.string.pos_setup_recorded_original_activation_event_ar), it.value)) }
                                    }
                                    PosInfoDetailsButton(
                                        title = posText(Res.string.pos_w18_stp_policy_details_title_en, Res.string.pos_w18_stp_policy_details_title_ar),
                                        subtitle = posText(Res.string.pos_w17_stp_security_details_sub_en, Res.string.pos_w17_stp_security_details_sub_ar),
                                        entries = selectedPolicyEntries,
                                        closeLabel = posText(Res.string.pos_w18_stp_details_close_en, Res.string.pos_w18_stp_details_close_ar),
                                        copyLabel = posText(Res.string.pos_w18_stp_details_copy_en, Res.string.pos_w18_stp_details_copy_ar),
                                        copiedLabel = posText(Res.string.pos_w18_stp_details_copied_en, Res.string.pos_w18_stp_details_copied_ar),
                                    )
                                }
                            }
                            Notice(
                                policyStageText(selected.stage),
                                caution = policyCautionStage,
                                code = "POS-SET-021",
                                screen = "setup.employee.policy.screen",
                            )
                            selected.outcome?.takeIf { it != LocalSetupEmployeePolicyOutcome.APPLIED }?.let {
                                Notice(policyOutcomeText(it), caution = true, code = "POS-SET-020", screen = "setup.employee.policy.screen")
                            }
                            if (!view.quickOwnerCustodyAvailable) {
                                ExpandableDetailsSection(
                                    title = posText(Res.string.pos_w17_stp_security_details_en, Res.string.pos_w17_stp_security_details_ar),
                                    subtitle = posText(Res.string.pos_w17_stp_security_details_sub_en, Res.string.pos_w17_stp_security_details_sub_ar),
                                    initiallyExpanded = true,
                                ) {
                                    ScopeDetails(selected.scope)
                                    ReviewField(posText(Res.string.pos_admin_original_request_en, Res.string.pos_admin_original_request_ar), selected.originalRequestId.value)
                                    selected.originalActionId?.let { ReviewField(posText(Res.string.pos_setup_original_policy_approval_action_en, Res.string.pos_setup_original_policy_approval_action_ar), it.value) }
                                    selected.actorId?.let { ReviewField(posText(Res.string.pos_setup_exact_employee_id_en, Res.string.pos_setup_exact_employee_id_ar), it.value) }
                                    selected.nativePhase?.let { ReviewField(posText(Res.string.pos_setup_retained_original_phase_en, Res.string.pos_setup_retained_original_phase_ar), policyNativePhaseText(it), code = false) }
                                    selected.eventId?.let { ReviewField(posText(Res.string.pos_setup_recorded_original_activation_event_en, Res.string.pos_setup_recorded_original_activation_event_ar), it.value) }
                                }
                            }
                        }
                        if (selected.stage == LocalSetupEmployeePolicyStage.DEFINITION) {
                            PosCard {
                                val currentLanguage = LocalAppLanguage.current
                                val knownEmployees = if (view.quickOwnerCustodyAvailable) {
                                    val distinctEmployeeChoices = buildList {
                                        selected.suggestedTarget?.let { t ->
                                            add(t.actorId to t.login?.takeIf { it.isNotBlank() })
                                        }
                                        view.employeePolicies?.suggestedTarget?.let { t ->
                                            add(t.actorId to t.login?.takeIf { it.isNotBlank() })
                                        }
                                        view.employeePolicies?.originals.orEmpty().forEach { ref ->
                                            add(ref.actorId to null)
                                        }
                                        view.employeeEnrollments?.originals.orEmpty().forEach { ref ->
                                            add(ref.actorId to null)
                                        }
                                    }.distinctBy { it.first }
                                    distinctEmployeeChoices.mapIndexed { idx, (id, login) ->
                                        id to (login ?: posText(
                                            Res.string.pos_w18_stp_employee_numbered_en,
                                            Res.string.pos_w18_stp_employee_numbered_ar,
                                            currentLanguage.digits((idx + 1).toString()),
                                        ))
                                    }
                                } else {
                                    remember(view.employeePolicy, view.employeePolicies, view.employeeEnrollments) {
                                        buildList {
                                            selected.suggestedTarget?.let { t ->
                                                add(t.actorId to (t.login?.takeIf { it.isNotBlank() } ?: t.actorId.value.takeLast(8)))
                                            }
                                            view.employeePolicies?.suggestedTarget?.let { t ->
                                                add(t.actorId to (t.login?.takeIf { it.isNotBlank() } ?: t.actorId.value.takeLast(8)))
                                            }
                                            view.employeePolicies?.originals.orEmpty().forEach { ref ->
                                                add(ref.actorId to ref.actorId.value.takeLast(8))
                                            }
                                            view.employeeEnrollments?.originals.orEmpty().forEach { ref ->
                                                add(ref.actorId to ref.actorId.value.takeLast(8))
                                            }
                                        }.distinctBy { it.first }
                                    }
                                }
                                val knownTargets = if (view.quickOwnerCustodyAvailable) {
                                    val deviceTargets = view.deviceAdmissions?.originals.orEmpty()
                                        .map { it.deviceId }
                                        .distinct()
                                        .mapIndexed { idx, devId ->
                                            devId to posText(
                                                Res.string.pos_w18_stp_device_numbered_en,
                                                Res.string.pos_w18_stp_device_numbered_ar,
                                                currentLanguage.digits((idx + 1).toString()),
                                            )
                                        }
                                    (knownEmployees + deviceTargets).distinctBy { it.first }
                                } else {
                                    remember(knownEmployees, view.deviceAdmissions) {
                                        buildList {
                                            addAll(knownEmployees)
                                            view.deviceAdmissions?.originals.orEmpty().forEach { dev ->
                                                add(dev.deviceId to dev.deviceId.value.takeLast(8))
                                            }
                                        }.distinctBy { it.first }
                                    }
                                }
                                LocalSetupEmployeePolicyInputs(
                                    review = selected,
                                    enabled = enabled,
                                    prepare = controller::prepareEmployeePolicy,
                                    currency = currency,
                                    employeeChoices = knownEmployees,
                                    targetChoices = knownTargets,
                                    initialHumanFriendlyUnits = view.quickOwnerCustodyAvailable,
                                )
                                PosSecondaryButton(
                                    text = posText(Res.string.pos_setup_cancel_this_unsubmitted_editor_en, Res.string.pos_setup_cancel_this_unsubmitted_editor_ar),
                                    onClick = { controller.finishEmployeePolicy(selected.reviewId) },
                                    enabled = enabled,
                                )
                            }
                        }
                        if (policy != null) {
                            PosCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CardHeading(
                                        if (selected.requested == null) posText(Res.string.pos_setup_entered_complete_policy_native_revie_en, Res.string.pos_setup_entered_complete_policy_native_revie_ar)
                                        else posText(Res.string.pos_setup_complete_retained_policy_review_en, Res.string.pos_setup_complete_retained_policy_review_ar),
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (view.quickOwnerCustodyAvailable) {
                                        val policyReviewEntries = buildList {
                                            selected.headLogin?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_exact_company_head_login_en, Res.string.pos_setup_exact_company_head_login_ar), it)) }
                                            selected.rootFingerprint?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_company_root_fingerprint_en, Res.string.pos_setup_company_root_fingerprint_ar), it)) }
                                            selected.headAuthorityId?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_approving_head_authority_id_en, Res.string.pos_setup_approving_head_authority_id_ar), it.value)) }
                                            selected.headEnrollmentId?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_approving_head_enrollment_id_en, Res.string.pos_setup_approving_head_enrollment_id_ar), it.value)) }
                                            selected.authorityDigest?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_original_approval_digest_en, Res.string.pos_setup_original_approval_digest_ar), it)) }
                                            selected.requested?.let {
                                                add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_complete_definition_digest_en, Res.string.pos_setup_complete_definition_digest_ar), it.definitionDigest.value))
                                                add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_exact_activation_request_digest_en, Res.string.pos_setup_exact_activation_request_digest_ar), it.request.contentDigest.value))
                                            }
                                            add(PosTechnicalDetailEntry(posText(Res.string.pos_workflow_organization_scope_en, Res.string.pos_workflow_organization_scope_ar), policy.scope.organizationId.value))
                                            add(PosTechnicalDetailEntry(posText(Res.string.pos_workflow_company_scope_en, Res.string.pos_workflow_company_scope_ar), policy.scope.companyId.value))
                                            add(
                                                PosTechnicalDetailEntry(
                                                    posText(Res.string.pos_workflow_branch_scope_en, Res.string.pos_workflow_branch_scope_ar),
                                                    (policy.scope as? BranchScope)?.branchId?.value
                                                        ?: posText(Res.string.pos_workflow_company_scope_en, Res.string.pos_workflow_company_scope_ar),
                                                ),
                                            )
                                            add(PosTechnicalDetailEntry(posText(Res.string.pos_admin_policy_employee_id_en, Res.string.pos_admin_policy_employee_id_ar), policy.actorId.value))
                                            add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_expected_predecessor_revision_en, Res.string.pos_setup_expected_predecessor_revision_ar), (policy.revision.value - 1L).toString()))
                                            add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_requested_replacement_revision_en, Res.string.pos_setup_requested_replacement_revision_ar), policy.revision.value.toString()))
                                        }
                                        PosInfoDetailsButton(
                                            title = posText(Res.string.pos_w18_stp_policy_details_title_en, Res.string.pos_w18_stp_policy_details_title_ar),
                                            subtitle = posText(Res.string.pos_w17_stp_security_details_sub_en, Res.string.pos_w17_stp_security_details_sub_ar),
                                            entries = policyReviewEntries,
                                            closeLabel = posText(Res.string.pos_w18_stp_details_close_en, Res.string.pos_w18_stp_details_close_ar),
                                            copyLabel = posText(Res.string.pos_w18_stp_details_copy_en, Res.string.pos_w18_stp_details_copy_ar),
                                            copiedLabel = posText(Res.string.pos_w18_stp_details_copied_en, Res.string.pos_w18_stp_details_copied_ar),
                                        )
                                    }
                                }
                                BoxWithConstraints(Modifier.fillMaxWidth()) {
                                    if (maxWidth >= 560.dp) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            selected.companyName?.let {
                                                Box(Modifier.weight(1f)) {
                                                    ReviewField(posText(Res.string.pos_setup_company_en, Res.string.pos_setup_company_ar), it, code = false)
                                                }
                                            }
                                            selected.headName?.let {
                                                Box(Modifier.weight(1f)) {
                                                    ReviewField(posText(Res.string.pos_setup_named_company_head_en, Res.string.pos_setup_named_company_head_ar), it, code = false)
                                                }
                                            }
                                        }
                                    } else {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            selected.companyName?.let { ReviewField(posText(Res.string.pos_setup_company_en, Res.string.pos_setup_company_ar), it, code = false) }
                                            selected.headName?.let { ReviewField(posText(Res.string.pos_setup_named_company_head_en, Res.string.pos_setup_named_company_head_ar), it, code = false) }
                                        }
                                    }
                                }
                                ReviewField(posText(Res.string.pos_admin_complete_grant_count_en, Res.string.pos_admin_complete_grant_count_ar), policy.grants.size.toString())
                                if (policy.grants.isEmpty()) Notice(posText(Res.string.pos_setup_no_grants_are_included_no_current_gr_en, Res.string.pos_setup_no_grants_are_included_no_current_gr_ar), caution = true, code = "POS-SET-019", screen = "setup.employee.policy.screen")
                                if (!view.quickOwnerCustodyAvailable) {
                                    ExpandableDetailsSection(
                                        title = posText(Res.string.pos_w17_stp_security_details_en, Res.string.pos_w17_stp_security_details_ar),
                                        subtitle = posText(Res.string.pos_w17_stp_security_details_sub_en, Res.string.pos_w17_stp_security_details_sub_ar),
                                        initiallyExpanded = true,
                                    ) {
                                        selected.headLogin?.let { ReviewField(posText(Res.string.pos_setup_exact_company_head_login_en, Res.string.pos_setup_exact_company_head_login_ar), it) }
                                        selected.rootFingerprint?.let { ReviewField(posText(Res.string.pos_setup_company_root_fingerprint_en, Res.string.pos_setup_company_root_fingerprint_ar), it) }
                                        selected.headAuthorityId?.let { ReviewField(posText(Res.string.pos_setup_approving_head_authority_id_en, Res.string.pos_setup_approving_head_authority_id_ar), it.value) }
                                        selected.headEnrollmentId?.let { ReviewField(posText(Res.string.pos_setup_approving_head_enrollment_id_en, Res.string.pos_setup_approving_head_enrollment_id_ar), it.value) }
                                        selected.authorityDigest?.let { ReviewField(posText(Res.string.pos_setup_original_approval_digest_en, Res.string.pos_setup_original_approval_digest_ar), it) }
                                        selected.requested?.let {
                                            ReviewField(posText(Res.string.pos_setup_complete_definition_digest_en, Res.string.pos_setup_complete_definition_digest_ar), it.definitionDigest.value)
                                            ReviewField(posText(Res.string.pos_setup_exact_activation_request_digest_en, Res.string.pos_setup_exact_activation_request_digest_ar), it.request.contentDigest.value)
                                        }
                                        ScopeDetails(policy.scope)
                                        ReviewField(posText(Res.string.pos_admin_policy_employee_id_en, Res.string.pos_admin_policy_employee_id_ar), policy.actorId.value)
                                        ReviewField(posText(Res.string.pos_setup_expected_predecessor_revision_en, Res.string.pos_setup_expected_predecessor_revision_ar), (policy.revision.value - 1L).toString())
                                        ReviewField(posText(Res.string.pos_setup_requested_replacement_revision_en, Res.string.pos_setup_requested_replacement_revision_ar), policy.revision.value.toString())
                                    }
                                }
                            }
                        }
                    }
                            }
                        }
                    }
                if (selected == null) itemsIndexed(
                    view.employeePolicies?.originals.orEmpty(),
                    key = { _, orig -> orig.originalActionId.value },
                    contentType = { _, _ -> "policy-original" },
                ) { idx, original ->
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                        PosCard(
                            modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 16.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CardHeading(
                                    posText(
                                        Res.string.pos_w17_stp_policy_card_title_en,
                                        Res.string.pos_w17_stp_policy_card_title_ar,
                                        LocalAppLanguage.current.digits((idx + 1).toString()),
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                                StatusPill(policyNativePhaseText(original.phase), info = true)
                                if (view.quickOwnerCustodyAvailable) {
                                    PosInfoDetailsButton(
                                        title = posText(Res.string.pos_w18_stp_policy_details_title_en, Res.string.pos_w18_stp_policy_details_title_ar),
                                        entries = listOf(
                                            PosTechnicalDetailEntry(posText(Res.string.pos_admin_original_request_en, Res.string.pos_admin_original_request_ar), original.originalRequestId.value),
                                            PosTechnicalDetailEntry(posText(Res.string.pos_admin_employee_id_en, Res.string.pos_admin_employee_id_ar), original.actorId.value),
                                            PosTechnicalDetailEntry(posText(Res.string.pos_setup_original_phase_en, Res.string.pos_setup_original_phase_ar), policyNativePhaseText(original.phase), monospace = false),
                                        ),
                                        closeLabel = posText(Res.string.pos_w18_stp_details_close_en, Res.string.pos_w18_stp_details_close_ar),
                                        copyLabel = posText(Res.string.pos_w18_stp_details_copy_en, Res.string.pos_w18_stp_details_copy_ar),
                                        copiedLabel = posText(Res.string.pos_w18_stp_details_copied_en, Res.string.pos_w18_stp_details_copied_ar),
                                    )
                                }
                            }
                            if (!view.quickOwnerCustodyAvailable) {
                                ExpandableDetailsSection(
                                    title = posText(Res.string.pos_w17_stp_security_details_en, Res.string.pos_w17_stp_security_details_ar),
                                    initiallyExpanded = true,
                                ) {
                                    ReviewField(posText(Res.string.pos_admin_original_request_en, Res.string.pos_admin_original_request_ar), original.originalRequestId.value)
                                    ReviewField(posText(Res.string.pos_admin_employee_id_en, Res.string.pos_admin_employee_id_ar), original.actorId.value)
                                    ReviewField(posText(Res.string.pos_setup_original_phase_en, Res.string.pos_setup_original_phase_ar), policyNativePhaseText(original.phase), code = false)
                                }
                            }
                            PosSecondaryButton(
                                text = posText(Res.string.pos_setup_inspect_only_this_original_en, Res.string.pos_setup_inspect_only_this_original_ar),
                                onClick = { controller.inspectEmployeePolicy(original.originalRequestId) },
                                enabled = enabled,
                                glyph = Glyph.CHEVRON_RIGHT,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                itemsIndexed(
                    policy?.grants.orEmpty(),
                    key = { index, grant -> "grant-$index-${grant.hashCode()}" },
                    contentType = { _, _ -> "policy-grant" },
                ) { index, grant ->
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                        Box(Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 16.dp)) {
                            GrantDetails(
                                index = index,
                                grant = grant,
                                limitsInitiallyExpanded = !view.quickOwnerCustodyAvailable,
                                humanLabels = view.quickOwnerCustodyAvailable,
                            )
                        }
                    }
                }
                item {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                        Column(
                            Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                    if (policy != null) LocalSetupPolicyConfigurationReview(policy, humanFriendlyDurations = view.quickOwnerCustodyAvailable)
                    if (selected != null) {
                        when (selected.stage) {
                            LocalSetupEmployeePolicyStage.REVIEW -> if (selected.requested != null && selected.headLogin != null)
                                PosCard {
                                    EmployeePolicyHeadApproval(
                                        review = selected,
                                        enabled = enabled,
                                        useOneClickCustody = view.quickOwnerCustodyAvailable,
                                        approve = controller::approveEmployeePolicy,
                                        approveWithCustody = controller::approveEmployeePolicyWithCustody,
                                    )
                                }
                            LocalSetupEmployeePolicyStage.APPROVED -> if (selected.requested != null)
                                PosCard {
                                    EmployeePolicyActivation(selected, enabled, controller::activateApprovedEmployeePolicy)
                                }
                            LocalSetupEmployeePolicyStage.APPLIED, LocalSetupEmployeePolicyStage.NOT_RECORDED ->
                                PosSecondaryButton(
                                    text = posText(Res.string.pos_setup_keep_this_original_history_and_retur_en, Res.string.pos_setup_keep_this_original_history_and_retur_ar),
                                    onClick = { controller.finishEmployeePolicy(selected.reviewId) },
                                    enabled = enabled,
                                    glyph = Glyph.BACK,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            else -> Unit
                        }
                        if (selected.stage != LocalSetupEmployeePolicyStage.DEFINITION) PosSecondaryButton(
                            text = posText(Res.string.pos_setup_inspect_look_up_only_this_original_en, Res.string.pos_setup_inspect_look_up_only_this_original_ar),
                            onClick = { controller.lookupEmployeePolicy(selected.reviewId) },
                            enabled = enabled,
                            glyph = Glyph.REFRESH,
                            modifier = Modifier.fillMaxWidth(),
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
private fun EmployeePolicyHeadApproval(
    review: LocalSetupEmployeePolicyView,
    enabled: Boolean,
    useOneClickCustody: Boolean,
    approve: (DomainId, CharArray) -> Unit,
    approveWithCustody: (DomainId) -> Unit,
) {
    var secret by remember(review.reviewId) { mutableStateOf("") }
    var consent by remember(review.reviewId) { mutableStateOf(false) }
    DisposableEffect(review.reviewId, enabled) { onDispose { secret = ""; consent = false } }
    if (!useOneClickCustody) {
        SetupSecret(secret, { secret = it; consent = false }, posText(Res.string.pos_setup_existing_named_company_head_password_en, Res.string.pos_setup_existing_named_company_head_password_ar), enabled, error = passwordError(secret))
    }
    Consent(posText(Res.string.pos_setup_i_reviewed_the_exact_employee_both_r_en, Res.string.pos_setup_i_reviewed_the_exact_employee_both_r_ar), consent, enabled) { consent = it }
    PosPrimaryButton(
        text = posText(Res.string.pos_setup_approve_this_original_policy_only_en, Res.string.pos_setup_approve_this_original_policy_only_ar),
        onClick = {
            if (useOneClickCustody) {
                secret = ""; consent = false
                approveWithCustody(review.reviewId)
            } else {
                val head = secret.toCharArray()
                try { secret = ""; consent = false; approve(review.reviewId, head) }
                finally { head.fill('\u0000') }
            }
        },
        enabled = enabled && consent && (useOneClickCustody || secret.length in 12..256),
        glyph = Glyph.CHECK,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun EmployeePolicyActivation(review: LocalSetupEmployeePolicyView, enabled: Boolean, activate: (DomainId) -> Unit) {
    var consent by remember(review.reviewId) { mutableStateOf(false) }
    DisposableEffect(review.reviewId, enabled) { onDispose { consent = false } }
    Consent(posText(Res.string.pos_setup_activate_the_unchanged_complete_poli_en, Res.string.pos_setup_activate_the_unchanged_complete_poli_ar), consent, enabled) { consent = it }
    PosPrimaryButton(
        text = posText(Res.string.pos_setup_activate_this_approved_original_en, Res.string.pos_setup_activate_this_approved_original_ar),
        onClick = { consent = false; activate(review.reviewId) },
        enabled = enabled && consent,
        glyph = Glyph.CHECK_CIRCLE,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun policyStageText(stage: LocalSetupEmployeePolicyStage): String = when (stage) {
    LocalSetupEmployeePolicyStage.DEFINITION -> posText(Res.string.pos_setup_enter_the_complete_replacement_nothi_en, Res.string.pos_setup_enter_the_complete_replacement_nothi_ar)
    LocalSetupEmployeePolicyStage.PREPARATION_UNRESOLVED -> posText(Res.string.pos_setup_preparation_is_unresolved_keep_this_en, Res.string.pos_setup_preparation_is_unresolved_keep_this_ar)
    LocalSetupEmployeePolicyStage.REVIEW -> posText(Res.string.pos_setup_this_exact_complete_original_is_prep_en, Res.string.pos_setup_this_exact_complete_original_is_prep_ar)
    LocalSetupEmployeePolicyStage.APPROVAL_UNRESOLVED -> posText(Res.string.pos_setup_head_approval_is_unresolved_inspect_en, Res.string.pos_setup_head_approval_is_unresolved_inspect_ar)
    LocalSetupEmployeePolicyStage.APPROVED -> posText(Res.string.pos_setup_the_original_has_head_approval_activ_en, Res.string.pos_setup_the_original_has_head_approval_activ_ar)
    LocalSetupEmployeePolicyStage.ACTIVATION_UNRESOLVED -> posText(Res.string.pos_setup_the_original_activation_outcome_is_u_en, Res.string.pos_setup_the_original_activation_outcome_is_u_ar)
    LocalSetupEmployeePolicyStage.APPLIED -> posText(Res.string.pos_setup_the_master_recorded_this_original_po_en, Res.string.pos_setup_the_master_recorded_this_original_po_ar)
    LocalSetupEmployeePolicyStage.NOT_RECORDED -> posText(Res.string.pos_setup_this_rejected_original_has_no_record_en, Res.string.pos_setup_this_rejected_original_has_no_record_ar)
    LocalSetupEmployeePolicyStage.ORIGINAL_UNRESOLVED -> posText(Res.string.pos_setup_the_exact_original_cannot_currently_en, Res.string.pos_setup_the_exact_original_cannot_currently_ar)
}

@Composable
private fun policyOutcomeText(outcome: LocalSetupEmployeePolicyOutcome): String = when (outcome) {
    LocalSetupEmployeePolicyOutcome.APPLIED -> posText(Res.string.pos_setup_original_activation_recorded_en, Res.string.pos_setup_original_activation_recorded_ar)
    LocalSetupEmployeePolicyOutcome.NOT_RECORDED -> posText(Res.string.pos_setup_no_activation_was_recorded_at_this_l_en, Res.string.pos_setup_no_activation_was_recorded_at_this_l_ar)
    LocalSetupEmployeePolicyOutcome.DENIED -> posText(Res.string.pos_setup_the_request_or_result_read_was_refus_en, Res.string.pos_setup_the_request_or_result_read_was_refus_ar)
    LocalSetupEmployeePolicyOutcome.UNAVAILABLE -> posText(Res.string.pos_setup_the_original_operation_or_result_rea_006bce_en, Res.string.pos_setup_the_original_operation_or_result_rea_006bce_ar)
    LocalSetupEmployeePolicyOutcome.STORAGE_UNCERTAIN -> posText(Res.string.pos_setup_the_original_storage_or_operation_ou_en, Res.string.pos_setup_the_original_storage_or_operation_ou_ar)
    LocalSetupEmployeePolicyOutcome.BUSY -> posText(Res.string.pos_setup_the_original_operation_or_lookup_is_95453f_en, Res.string.pos_setup_the_original_operation_or_lookup_is_95453f_ar)
}

@Composable
private fun policyNativePhaseText(phase: LocalEmployeePolicyActivationPhase): String = when (phase) {
    LocalEmployeePolicyActivationPhase.PREPARED -> posText(Res.string.pos_setup_prepared_en, Res.string.pos_setup_prepared_ar)
    LocalEmployeePolicyActivationPhase.SIGNING_INTENT -> posText(Res.string.pos_setup_original_signing_unresolved_en, Res.string.pos_setup_original_signing_unresolved_ar)
    LocalEmployeePolicyActivationPhase.APPROVED -> posText(Res.string.pos_setup_head_approved_en, Res.string.pos_setup_head_approved_ar)
    LocalEmployeePolicyActivationPhase.DISPATCH_INTENT -> posText(Res.string.pos_setup_original_activation_dispatch_retaine_en, Res.string.pos_setup_original_activation_dispatch_retaine_ar)
    LocalEmployeePolicyActivationPhase.CONSUMPTION_INTENT -> posText(Res.string.pos_setup_original_activation_consumption_reta_en, Res.string.pos_setup_original_activation_consumption_reta_ar)
    LocalEmployeePolicyActivationPhase.CONSUMED -> posText(Res.string.pos_setup_original_activation_consumed_en, Res.string.pos_setup_original_activation_consumed_ar)
    LocalEmployeePolicyActivationPhase.REJECTED -> posText(Res.string.pos_setup_original_rejected_en, Res.string.pos_setup_original_rejected_ar)
}
