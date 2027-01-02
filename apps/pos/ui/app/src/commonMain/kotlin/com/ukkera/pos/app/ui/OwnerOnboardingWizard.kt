package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalAcknowledgementResult
import com.ukkera.pos.app.LocalAction
import com.ukkera.pos.app.LocalCommandIntent
import com.ukkera.pos.app.LocalField
import com.ukkera.pos.app.LocalFormField
import com.ukkera.pos.app.LocalOperationResult
import com.ukkera.pos.app.LocalPendingPhase
import com.ukkera.pos.app.LocalPurchasingSection
import com.ukkera.pos.app.LocalPurchasingUiQuery
import com.ukkera.pos.app.LocalReadResult
import com.ukkera.pos.app.LocalRecord
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalRecordedDecision
import com.ukkera.pos.app.LocalReferenceQuery
import com.ukkera.pos.app.LocalReferenceResult
import com.ukkera.pos.app.LocalReferenceSource
import com.ukkera.pos.app.LocalScalarInput
import com.ukkera.pos.app.LocalScalarValue
import com.ukkera.pos.app.LocalStageResult
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowGateway
import com.ukkera.pos.app.LocalWorkflowQuery
import com.ukkera.pos.app.RuntimePresentation
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.ensureCashCustodianConfiguredUi
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.setup.GuidedPairing
import com.ukkera.pos.app.setup.LocalBranchOperatingMode
import com.ukkera.pos.app.setup.LocalSelfRegistrationStatus
import com.ukkera.pos.app.setup.LocalSetupController
import com.ukkera.pos.app.setup.LocalSetupLanStatus
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.app.setup.MasterPendingEmployeeApprovalsCard
import com.ukkera.pos.app.setup.PairingJourney
import com.ukkera.pos.app.training.TrainingAnchorIds
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal val LocalOwnerOnboardingActive = compositionLocalOf { false }

private enum class OwnerOnboardingStep {
    MODE,
    CASH,
    SUPPLIER,
    TEAM,
}

private data class OnboardingCashSnapshot(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val readFailed: Boolean = false,
    val handlerConfigured: Boolean = false,
    val drawers: List<LocalRecord> = emptyList(),
    val safes: List<LocalRecord> = emptyList(),
    val hasOpenSession: Boolean = false,
    val safeConfigureVersion: Int = 1,
    val safeInitialCustodian: LocalScalarValue? = null,
) {
    val cashVerified: Boolean
        get() = loaded && handlerConfigured && (drawers.isNotEmpty() || hasOpenSession)
}

private data class OnboardingSupplierSnapshot(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val readFailed: Boolean = false,
    val activeSuppliers: List<LocalText> = emptyList(),
    val supplierCreateVersion: Int = 1,
)

private suspend fun readOnboardingCashSnapshot(
    workflows: LocalWorkflowGateway,
    actorId: DomainId,
): OnboardingCashSnapshot {
    return when (val result = runCatching { workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH)) }
        .onFailure { if (it is CancellationException) throw it }
        .getOrNull()
    ) {
        is LocalReadResult.Available -> {
            val page = result.page
            val handlerConfigured = page.records.any {
                it.reference.kind == LocalRecordKind.CUSTODIAN &&
                    it.reference.id == actorId &&
                    it.reference.revision != null
            }
            val drawers = page.records.filter { it.reference.kind == LocalRecordKind.DRAWER }
            val safes = page.records.filter { it.reference.kind == LocalRecordKind.SAFE }
            val hasOpenSession = page.records.any { it.reference.kind == LocalRecordKind.CASH_SESSION }
            val safeForm = page.forms.firstOrNull { it.action == LocalAction.SAFE_CONFIGURE }
            val safeCustodianInitial = safeForm?.fields
                ?.filterIsInstance<LocalFormField.Scalar>()
                ?.firstOrNull { it.field == LocalField.CUSTODIAN_ID }
                ?.initialValue
            OnboardingCashSnapshot(
                loading = false,
                loaded = true,
                readFailed = false,
                handlerConfigured = handlerConfigured,
                drawers = drawers,
                safes = safes,
                hasOpenSession = hasOpenSession,
                safeConfigureVersion = safeForm?.version ?: 1,
                safeInitialCustodian = safeCustodianInitial,
            )
        }
        else -> OnboardingCashSnapshot(
            loading = false,
            loaded = false,
            readFailed = true,
        )
    }
}

private suspend fun configureStoreSafeInline(
    workflows: LocalWorkflowGateway,
    actorId: DomainId,
    safeLabel: String,
    fallbackSafeLabel: String,
    formVersion: Int,
    initialCustodian: LocalScalarValue?,
): Boolean {
    val cleanLabel = safeLabel.trim().ifEmpty { fallbackSafeLabel }
    val custodianVal = initialCustodian ?: LocalScalarValue.Identifier(actorId)
    val intent = LocalCommandIntent(
        operationId = OperationId.random(),
        action = LocalAction.SAFE_CONFIGURE,
        formVersion = formVersion,
        reference = null,
        values = listOf(
            LocalScalarInput(LocalField.CUSTODY_ID, LocalScalarValue.Identifier(DomainId.random())),
            LocalScalarInput(LocalField.CUSTODIAN_ID, custodianVal),
            LocalScalarInput(LocalField.LABEL, LocalScalarValue.Text(cleanLabel)),
        ),
    )
    val staged = try {
        workflows.stage(intent)
    } catch (c: CancellationException) {
        throw c
    } catch (_: Throwable) {
        return false
    }
    if (staged !is LocalStageResult.Staged) return false
    val opId = staged.operation.operationId
    val submitted = try {
        workflows.submit(opId)
    } catch (c: CancellationException) {
        throw c
    } catch (_: Throwable) {
        return false
    }
    val recorded = when (submitted) {
        is LocalOperationResult.Recorded -> submitted
        is LocalOperationResult.Pending -> {
            if (submitted.operation.phase == LocalPendingPhase.RECORDED_UNACKNOWLEDGED) {
                runCatching { workflows.acknowledgeRecorded(submitted.operation.operationId) }
                    .onFailure { if (it is CancellationException) throw it }
            }
            return false
        }
        is LocalOperationResult.Unresolved -> {
            val lookedUp = runCatching { workflows.lookup(opId) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()
            lookedUp as? LocalOperationResult.Recorded ?: return false
        }
    }
    var acked = false
    repeat(2) { attempt ->
        val ack = try {
            workflows.acknowledgeRecorded(recorded.operationId)
        } catch (c: CancellationException) {
            throw c
        } catch (_: Throwable) {
            null
        }
        if (ack is LocalAcknowledgementResult.Acknowledged) {
            acked = true
            return@repeat
        }
        if (attempt == 0) delay(150L)
    }
    return acked && recorded.decision == LocalRecordedDecision.APPLIED
}

private suspend fun readOnboardingSupplierSnapshot(
    workflows: LocalWorkflowGateway,
): OnboardingSupplierSnapshot {
    val pageRead = runCatching {
        workflows.read(
            LocalWorkflowQuery(
                LocalWorkflow.PURCHASING,
                purchasing = LocalPurchasingUiQuery(LocalPurchasingSection.SUPPLIERS),
            ),
        )
    }.onFailure { if (it is CancellationException) throw it }.getOrNull()

    val page = (pageRead as? LocalReadResult.Available)?.page
    val createFormVersion = page?.forms?.firstOrNull { it.action == LocalAction.SUPPLIER_CREATE }?.version ?: 1
    val fromPage = page?.records.orEmpty()
        .filter {
            it.reference.kind == LocalRecordKind.SUPPLIER &&
                !it.status?.english.equals("Inactive", ignoreCase = true)
        }
        .map { it.title }

    if (fromPage.isNotEmpty()) {
        return OnboardingSupplierSnapshot(
            loading = false,
            loaded = true,
            readFailed = false,
            activeSuppliers = fromPage,
            supplierCreateVersion = createFormVersion,
        )
    }

    val refs = runCatching {
        workflows.references(LocalReferenceQuery(LocalReferenceSource(LocalRecordKind.SUPPLIER)))
    }.onFailure { if (it is CancellationException) throw it }.getOrNull()
    val fromRefs = (refs as? LocalReferenceResult.Available)?.page?.choices.orEmpty()
        .filter { it.reference.kind == LocalRecordKind.SUPPLIER }
        .map { it.label }

    if (page != null || refs is LocalReferenceResult.Available) {
        return OnboardingSupplierSnapshot(
            loading = false,
            loaded = true,
            readFailed = false,
            activeSuppliers = fromRefs,
            supplierCreateVersion = createFormVersion,
        )
    }

    return OnboardingSupplierSnapshot(
        loading = false,
        loaded = false,
        readFailed = true,
        activeSuppliers = emptyList(),
        supplierCreateVersion = createFormVersion,
    )
}

/**
 * Reusable visual mode card for selecting Solo Mode vs Team / Multi-Device Mode.
 * Shared between the First-Login Owner Onboarding Wizard and Settings -> Store Mode.
 */
@Composable
internal fun OperatingModeOptionCard(
    title: String,
    tagline: String,
    description: String,
    glyph: Glyph,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUkkeraTokens.current
    val borderColor = if (selected) tokens.brand.action else tokens.border.default
    val containerColor = if (selected) tokens.brand.container else tokens.surface.card
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .semantics { this.selected = selected }
            .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick),
        color = containerColor,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(if (selected) 2.dp else 1.dp, borderColor),
        shadowElevation = if (selected) 2.dp else 0.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = if (selected) tokens.brand.action else tokens.surface.sunken,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    PosIcon(
                        glyph = glyph,
                        tint = if (selected) tokens.brand.actionOn else tokens.text.secondary,
                        modifier = Modifier.padding(10.dp).size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) tokens.brand.onContainer else tokens.text.primary,
                    )
                    Text(
                        text = tagline,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) tokens.brand.action else tokens.text.secondary,
                    )
                }
                if (selected) {
                    StatusPill(
                        text = posText(
                            Res.string.pos_w18_onb_mode_selected_en,
                            Res.string.pos_w18_onb_mode_selected_ar,
                        ),
                    )
                }
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) tokens.brand.onContainer else tokens.text.secondary,
            )
        }
    }
}

/**
 * Settings -> Store Mode card showing the active operating mode status pill, Solo vs Team
 * mode switcher, and a 1-tap button to re-open the Owner Onboarding Wizard anytime.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StoreModeAndOnboardingCard(
    localSetupController: LocalSetupController?,
    setupView: LocalSetupView?,
    remoteMasterClient: Boolean,
    onReopenOwnerOnboarding: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    PosCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings-store-mode-card")
            .spotlightAnchor(TrainingAnchorIds.SETTINGS_STORE_MODE),
    ) {
        val currentMode = setupView?.branchOperatingMode ?: LocalBranchOperatingMode.TEAM
        val lanListening = setupView?.lan?.status == LocalSetupLanStatus.LISTENING
        val canSwitchMode = !remoteMasterClient && localSetupController != null && setupView != null && setupView.work == null

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            CardHeading(
                title = posText(
                    Res.string.pos_w18_onb_store_mode_title_en,
                    Res.string.pos_w18_onb_store_mode_title_ar,
                ),
                subtitle = posText(
                    Res.string.pos_w18_onb_store_mode_sub_en,
                    Res.string.pos_w18_onb_store_mode_sub_ar,
                ),
                modifier = Modifier.weight(1f),
            )
            if (!remoteMasterClient && setupView != null) {
                StatusPill(
                    text = when {
                        currentMode == LocalBranchOperatingMode.SOLO -> posText(
                            Res.string.pos_w18_onb_status_solo_en,
                            Res.string.pos_w18_onb_status_solo_ar,
                        )
                        lanListening -> posText(
                            Res.string.pos_w18_onb_status_team_lan_active_en,
                            Res.string.pos_w18_onb_status_team_lan_active_ar,
                        )
                        else -> posText(
                            Res.string.pos_w18_onb_status_team_en,
                            Res.string.pos_w18_onb_status_team_ar,
                        )
                    },
                    info = currentMode == LocalBranchOperatingMode.SOLO,
                )
            }
        }

        if (remoteMasterClient || localSetupController == null || setupView == null) {
            Notice(
                text = posText(
                    Res.string.pos_w18_onb_store_mode_remote_notice_en,
                    Res.string.pos_w18_onb_store_mode_remote_notice_ar,
                ),
                info = true,
            )
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val sideBySide = maxWidth >= 560.dp
                if (sideBySide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OperatingModeOptionCard(
                            title = posText(Res.string.pos_w18_onb_mode_solo_title_en, Res.string.pos_w18_onb_mode_solo_title_ar),
                            tagline = posText(Res.string.pos_w18_onb_mode_solo_tagline_en, Res.string.pos_w18_onb_mode_solo_tagline_ar),
                            description = posText(Res.string.pos_w18_onb_mode_solo_desc_en, Res.string.pos_w18_onb_mode_solo_desc_ar),
                            glyph = Glyph.PERSON,
                            selected = currentMode == LocalBranchOperatingMode.SOLO,
                            enabled = canSwitchMode,
                            onClick = {
                                if (currentMode != LocalBranchOperatingMode.SOLO) {
                                    localSetupController.setBranchOperatingMode(LocalBranchOperatingMode.SOLO)
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("settings-mode-solo"),
                        )
                        OperatingModeOptionCard(
                            title = posText(Res.string.pos_w18_onb_mode_team_title_en, Res.string.pos_w18_onb_mode_team_title_ar),
                            tagline = posText(Res.string.pos_w18_onb_mode_team_tagline_en, Res.string.pos_w18_onb_mode_team_tagline_ar),
                            description = posText(Res.string.pos_w18_onb_mode_team_desc_en, Res.string.pos_w18_onb_mode_team_desc_ar),
                            glyph = Glyph.DEVICES,
                            selected = currentMode == LocalBranchOperatingMode.TEAM,
                            enabled = canSwitchMode,
                            onClick = {
                                if (currentMode != LocalBranchOperatingMode.TEAM) {
                                    localSetupController.setBranchOperatingMode(LocalBranchOperatingMode.TEAM)
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("settings-mode-team"),
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OperatingModeOptionCard(
                            title = posText(Res.string.pos_w18_onb_mode_solo_title_en, Res.string.pos_w18_onb_mode_solo_title_ar),
                            tagline = posText(Res.string.pos_w18_onb_mode_solo_tagline_en, Res.string.pos_w18_onb_mode_solo_tagline_ar),
                            description = posText(Res.string.pos_w18_onb_mode_solo_desc_en, Res.string.pos_w18_onb_mode_solo_desc_ar),
                            glyph = Glyph.PERSON,
                            selected = currentMode == LocalBranchOperatingMode.SOLO,
                            enabled = canSwitchMode,
                            onClick = {
                                if (currentMode != LocalBranchOperatingMode.SOLO) {
                                    localSetupController.setBranchOperatingMode(LocalBranchOperatingMode.SOLO)
                                }
                            },
                            modifier = Modifier.testTag("settings-mode-solo"),
                        )
                        OperatingModeOptionCard(
                            title = posText(Res.string.pos_w18_onb_mode_team_title_en, Res.string.pos_w18_onb_mode_team_title_ar),
                            tagline = posText(Res.string.pos_w18_onb_mode_team_tagline_en, Res.string.pos_w18_onb_mode_team_tagline_ar),
                            description = posText(Res.string.pos_w18_onb_mode_team_desc_en, Res.string.pos_w18_onb_mode_team_desc_ar),
                            glyph = Glyph.DEVICES,
                            selected = currentMode == LocalBranchOperatingMode.TEAM,
                            enabled = canSwitchMode,
                            onClick = {
                                if (currentMode != LocalBranchOperatingMode.TEAM) {
                                    localSetupController.setBranchOperatingMode(LocalBranchOperatingMode.TEAM)
                                }
                            },
                            modifier = Modifier.testTag("settings-mode-team"),
                        )
                    }
                }
            }
        }

        if (onReopenOwnerOnboarding != null) {
            HorizontalDivider(color = Outline)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PosSecondaryButton(
                    text = posText(
                        Res.string.pos_w18_onb_reopen_wizard_btn_en,
                        Res.string.pos_w18_onb_reopen_wizard_btn_ar,
                    ),
                    glyph = Glyph.PLAY,
                    onClick = onReopenOwnerOnboarding,
                    modifier = Modifier
                        .testTag("settings-reopen-onboarding-btn")
                        .spotlightAnchor(TrainingAnchorIds.SETTINGS_REOPEN_ONBOARDING),
                )
            }
        }
    }
}

/**
 * Full-canvas in-window First-Login Owner Onboarding Wizard rendered INSIDE [PosSpotlightHost]
 * so Guided Training (`?`), Spotlight cutouts, and EN/AR switching work seamlessly on top.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OwnerOnboardingWizardOverlay(
    runtime: UkkeraRuntime,
    token: NavigationToken,
    presentation: RuntimePresentation,
    localSetupController: LocalSetupController,
    setupView: LocalSetupView,
    canDismissWithoutCompleting: Boolean,
    onDismissWithoutCompleting: () -> Unit,
    onOpenTrainingHub: () -> Unit,
    onCompleted: () -> Unit,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val scope = rememberCoroutineScope()
    val session = runtime.localSessionFor(token)

    var selectedMode by remember { mutableStateOf(setupView.branchOperatingMode) }
    var currentStep by remember { mutableStateOf(OwnerOnboardingStep.MODE) }
    var finishingOnboarding by remember { mutableStateOf(false) }

    // Step 2: Cash Setup state
    val defaultDrawerFallback = posText(Res.string.pos_w18_onb_drawer_default_name_en, Res.string.pos_w18_onb_drawer_default_name_ar)
    val defaultSafeFallback = posText(Res.string.pos_w18_onb_safe_default_name_en, Res.string.pos_w18_onb_safe_default_name_ar)
    var cashSnapshot by remember { mutableStateOf(OnboardingCashSnapshot(loading = true)) }
    var cashReloadNonce by remember { mutableIntStateOf(0) }
    val defaultNewDrawerFallback = posText(
        Res.string.pos_w18_onb_new_drawer_default_name_en,
        Res.string.pos_w18_onb_new_drawer_default_name_ar,
        language.digits((cashSnapshot.drawers.size + 1).coerceAtLeast(2).toString()),
    )
    var drawerName by remember { mutableStateOf(defaultDrawerFallback) }
    var drawerNameUserEdited by remember { mutableStateOf(false) }
    var addAnotherDrawer by remember { mutableStateOf(false) }
    var newDrawerName by remember { mutableStateOf(defaultNewDrawerFallback) }
    var newDrawerNameUserEdited by remember { mutableStateOf(false) }
    var addSafe by remember { mutableStateOf(false) }
    var safeName by remember { mutableStateOf(defaultSafeFallback) }
    var safeNameUserEdited by remember { mutableStateOf(false) }
    var cashVerifying by remember { mutableStateOf(false) }
    var cashError by remember { mutableStateOf<LocalText?>(null) }

    LaunchedEffect(defaultDrawerFallback, defaultNewDrawerFallback, defaultSafeFallback) {
        if (!drawerNameUserEdited) drawerName = defaultDrawerFallback
        if (!newDrawerNameUserEdited) newDrawerName = defaultNewDrawerFallback
        if (!safeNameUserEdited) safeName = defaultSafeFallback
    }

    // Step 3: Default Supplier state
    val defaultSupplierFallback = posText(Res.string.pos_w18_onb_default_supplier_name_en, Res.string.pos_w18_onb_default_supplier_name_ar)
    var supplierSnapshot by remember { mutableStateOf(OnboardingSupplierSnapshot(loading = true)) }
    var supplierReloadNonce by remember { mutableIntStateOf(0) }
    var creatingDefaultSupplier by remember { mutableStateOf(false) }
    var customSupplierOpen by remember { mutableStateOf(false) }
    var supplierError by remember { mutableStateOf<LocalText?>(null) }
    var supplierSuccessBanner by remember { mutableStateOf<LocalText?>(null) }

    // Step 4: Team & Devices state (Team Mode only)
    val pairingJourney = remember(localSetupController) { PairingJourney() }
    var pairModalOpen by remember(localSetupController) { mutableStateOf(false) }
    var teamActivityOccurred by remember { mutableStateOf(false) }

    LaunchedEffect(
        setupView.freshDevicePairing?.masterOriginals?.size,
        setupView.deviceAdmissions?.originals?.size,
        setupView.pendingEmployeeRegistrations,
    ) {
        if (setupView.freshDevicePairing?.masterOriginals?.isNotEmpty() == true ||
            setupView.deviceAdmissions?.originals?.isNotEmpty() == true ||
            setupView.pendingEmployeeRegistrations.any { it.status == LocalSelfRegistrationStatus.APPROVED }
        ) {
            teamActivityOccurred = true
        }
    }

    val steps = remember(selectedMode) {
        if (selectedMode == LocalBranchOperatingMode.SOLO) {
            listOf(OwnerOnboardingStep.MODE, OwnerOnboardingStep.CASH, OwnerOnboardingStep.SUPPLIER)
        } else {
            listOf(OwnerOnboardingStep.MODE, OwnerOnboardingStep.CASH, OwnerOnboardingStep.SUPPLIER, OwnerOnboardingStep.TEAM)
        }
    }
    val stepLabels = steps.map { step ->
        when (step) {
            OwnerOnboardingStep.MODE -> posText(Res.string.pos_w18_onb_step_mode_short_en, Res.string.pos_w18_onb_step_mode_short_ar)
            OwnerOnboardingStep.CASH -> posText(Res.string.pos_w18_onb_step_cash_short_en, Res.string.pos_w18_onb_step_cash_short_ar)
            OwnerOnboardingStep.SUPPLIER -> posText(Res.string.pos_w18_onb_step_supplier_short_en, Res.string.pos_w18_onb_step_supplier_short_ar)
            OwnerOnboardingStep.TEAM -> posText(Res.string.pos_w18_onb_step_team_short_en, Res.string.pos_w18_onb_step_team_short_ar)
        }
    }
    val currentStepIndex = steps.indexOf(currentStep).coerceAtLeast(0)

    // Live CASH read on entering Step 2
    LaunchedEffect(currentStep, session, cashReloadNonce) {
        if (currentStep != OwnerOnboardingStep.CASH) return@LaunchedEffect
        val liveSession = session ?: return@LaunchedEffect
        cashSnapshot = cashSnapshot.copy(loading = true, readFailed = false)
        cashSnapshot = readOnboardingCashSnapshot(liveSession.workflows, liveSession.display.actorId)
    }

    // Live PURCHASING/SUPPLIERS read on entering Step 3
    LaunchedEffect(currentStep, session, supplierReloadNonce) {
        if (currentStep != OwnerOnboardingStep.SUPPLIER) return@LaunchedEffect
        val liveSession = session ?: return@LaunchedEffect
        supplierSnapshot = supplierSnapshot.copy(loading = true, readFailed = false)
        supplierSnapshot = readOnboardingSupplierSnapshot(liveSession.workflows)
    }

    // Step 4: unlock setup presentation & refresh pending employee approvals
    LaunchedEffect(currentStep, setupView.locked, setupView.phase, setupView.work) {
        if (currentStep != OwnerOnboardingStep.TEAM) return@LaunchedEffect
        if (setupView.locked && setupView.work == null &&
            setupView.phase !in setOf(LocalSetupPhase.CLOSING, LocalSetupPhase.CLOSED)
        ) {
            localSetupController.resumePresentation()
        } else if (!setupView.locked) {
            localSetupController.refreshPendingEmployeeRegistrations()
        }
    }

    fun finishOnboarding() {
        if (finishingOnboarding || cashVerifying || creatingDefaultSupplier || setupView.work != null) return
        finishingOnboarding = true
        localSetupController.completeOwnerOnboarding(selectedMode)
        runtime.notifyBranchDataMutated()
        runtime.notifyPendingChanged()
        onCompleted()
    }

    fun confirmAndVerifyCashSetup() {
        if (cashVerifying) return
        val liveSession = session
        if (liveSession == null) {
            cashError = posLocalText(Res.string.pos_w18_onb_cash_failed_en, Res.string.pos_w18_onb_cash_failed_ar)
            return
        }
        val hasExistingDrawers = cashSnapshot.drawers.isNotEmpty()
        val shouldCreateExtraDrawer = hasExistingDrawers && addAnotherDrawer
        val requestedDrawerLabel = when {
            !hasExistingDrawers -> drawerName.trim()
            shouldCreateExtraDrawer -> newDrawerName.trim()
            else -> defaultDrawerFallback
        }
        if ((!hasExistingDrawers || shouldCreateExtraDrawer) && requestedDrawerLabel.isEmpty()) {
            cashError = posLocalText(Res.string.pos_w18_onb_cash_drawer_name_req_en, Res.string.pos_w18_onb_cash_drawer_name_req_ar)
            return
        }
        val trimmedSafe = safeName.trim()
        if (addSafe && cashSnapshot.safes.isEmpty() && trimmedSafe.isEmpty()) {
            cashError = posLocalText(Res.string.pos_w18_onb_cash_safe_name_req_en, Res.string.pos_w18_onb_cash_safe_name_req_ar)
            return
        }
        cashVerifying = true
        cashError = null
        scope.launch {
            try {
                val outcome = ensureCashCustodianConfiguredUi(
                    workflows = liveSession.workflows,
                    actorId = liveSession.display.actorId,
                    ensureDefaultDrawer = true,
                    defaultDrawerLabel = requestedDrawerLabel,
                    forceCreateDrawer = shouldCreateExtraDrawer,
                )
                if (!outcome.custodianReady || !outcome.drawerReady) {
                    cashSnapshot = readOnboardingCashSnapshot(liveSession.workflows, liveSession.display.actorId)
                    cashError = posLocalText(Res.string.pos_w18_onb_cash_failed_en, Res.string.pos_w18_onb_cash_failed_ar)
                    return@launch
                }
                if (shouldCreateExtraDrawer) {
                    addAnotherDrawer = false
                    newDrawerNameUserEdited = false
                }
                val afterDrawer = readOnboardingCashSnapshot(liveSession.workflows, liveSession.display.actorId)
                if (addSafe && afterDrawer.safes.isEmpty()) {
                    val safeSaved = configureStoreSafeInline(
                        workflows = liveSession.workflows,
                        actorId = liveSession.display.actorId,
                        safeLabel = trimmedSafe,
                        fallbackSafeLabel = defaultSafeFallback,
                        formVersion = afterDrawer.safeConfigureVersion,
                        initialCustodian = afterDrawer.safeInitialCustodian,
                    )
                    if (!safeSaved) {
                        cashSnapshot = readOnboardingCashSnapshot(liveSession.workflows, liveSession.display.actorId)
                        cashError = posLocalText(Res.string.pos_w18_onb_cash_safe_failed_en, Res.string.pos_w18_onb_cash_safe_failed_ar)
                        return@launch
                    }
                }
                val verified = readOnboardingCashSnapshot(liveSession.workflows, liveSession.display.actorId)
                cashSnapshot = verified
                val safeSatisfied = !addSafe || verified.safes.isNotEmpty()
                if (verified.cashVerified && safeSatisfied) {
                    runtime.notifyBranchDataMutated()
                    runtime.notifyPendingChanged()
                    currentStep = OwnerOnboardingStep.SUPPLIER
                } else {
                    cashError = if (!safeSatisfied) {
                        posLocalText(Res.string.pos_w18_onb_cash_safe_failed_en, Res.string.pos_w18_onb_cash_safe_failed_ar)
                    } else {
                        posLocalText(Res.string.pos_w18_onb_cash_failed_en, Res.string.pos_w18_onb_cash_failed_ar)
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (_: Throwable) {
                cashError = posLocalText(Res.string.pos_w18_onb_cash_failed_en, Res.string.pos_w18_onb_cash_failed_ar)
            } finally {
                cashVerifying = false
            }
        }
    }

    fun createDefaultSupplierNow(advanceOnSuccess: Boolean = false) {
        if (creatingDefaultSupplier) return
        val liveSession = session
        if (liveSession == null) {
            supplierError = posLocalText(Res.string.pos_w18_onb_supplier_failed_en, Res.string.pos_w18_onb_supplier_failed_ar)
            return
        }
        creatingDefaultSupplier = true
        supplierError = null
        scope.launch {
            try {
                when (
                    val outcome = createLocalSupplierInline(
                        workflows = liveSession.workflows,
                        englishName = DEFAULT_INLINE_SUPPLIER_EN,
                        arabicName = DEFAULT_INLINE_SUPPLIER_AR,
                        preferredFormVersion = supplierSnapshot.supplierCreateVersion,
                    )
                ) {
                    is QuickSupplierCreateOutcome.Created -> {
                        runtime.notifyBranchDataMutated()
                        runtime.notifyPendingChanged()
                        val displayName = language.text(outcome.name)
                        supplierSuccessBanner = LocalText(
                            english = posResolvedText(
                                AppLanguage.ENGLISH,
                                Res.string.pos_w18_onb_supplier_created_ok_en,
                                Res.string.pos_w18_onb_supplier_created_ok_ar,
                                outcome.name.english,
                            ),
                            arabic = posResolvedText(
                                AppLanguage.ARABIC,
                                Res.string.pos_w18_onb_supplier_created_ok_en,
                                Res.string.pos_w18_onb_supplier_created_ok_ar,
                                outcome.name.arabic.ifBlank { displayName },
                            ),
                        )
                        val refreshed = readOnboardingSupplierSnapshot(liveSession.workflows)
                        supplierSnapshot = refreshed
                        if (advanceOnSuccess) {
                            if (refreshed.activeSuppliers.isNotEmpty()) {
                                if (selectedMode == LocalBranchOperatingMode.SOLO) {
                                    finishOnboarding()
                                } else {
                                    currentStep = OwnerOnboardingStep.TEAM
                                }
                            } else {
                                supplierError = posLocalText(Res.string.pos_w18_onb_supplier_failed_en, Res.string.pos_w18_onb_supplier_failed_ar)
                            }
                        }
                    }
                    is QuickSupplierCreateOutcome.Rejected -> {
                        supplierError = outcome.message
                    }
                    is QuickSupplierCreateOutcome.Problem,
                    QuickSupplierCreateOutcome.PendingRecovery,
                    -> {
                        runtime.notifyPendingChanged()
                        supplierError = posLocalText(Res.string.pos_w18_onb_supplier_failed_en, Res.string.pos_w18_onb_supplier_failed_ar)
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (_: Throwable) {
                supplierError = posLocalText(Res.string.pos_w18_onb_supplier_failed_en, Res.string.pos_w18_onb_supplier_failed_ar)
            } finally {
                creatingDefaultSupplier = false
            }
        }
    }

    val branchNameFallback = posText(Res.string.pos_w18_onb_welcome_fallback_en, Res.string.pos_w18_onb_welcome_fallback_ar)
    val cleanBranchName = sanitizeDisplayTitle(
        presentation.display?.branchName ?: setupView.native?.branchName.orEmpty(),
        branchNameFallback,
    )

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("owner-onboarding-wizard-overlay"),
        color = CanvasBg,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Chrome Bar (Store Badge + Language Switch + Guided Training ? + Optional Close)
            Surface(
                color = SurfaceWhite,
                shadowElevation = 1.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val showTopBranchName = maxWidth >= 520.dp
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill(
                            text = posText(
                                Res.string.pos_w18_onb_header_badge_en,
                                Res.string.pos_w18_onb_header_badge_ar,
                            ),
                        )
                        if (showTopBranchName) {
                            Text(
                                text = cleanBranchName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                        TextButton(
                            onClick = {
                                val nextLang = if (presentation.language == AppLanguage.ENGLISH) {
                                    AppLanguage.ARABIC
                                } else {
                                    AppLanguage.ENGLISH
                                }
                                runtime.changeLanguage(nextLang)
                            },
                            modifier = Modifier.touchTarget(),
                        ) {
                            Text(
                                text = posText(Res.string.arabic_en, Res.string.english_en),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                        PosSecondaryButton(
                            text = posText(Res.string.pos_w18_onb_help_btn_en, Res.string.pos_w18_onb_help_btn_ar),
                            glyph = Glyph.HELP,
                            onClick = onOpenTrainingHub,
                            modifier = Modifier.testTag("onboarding-help-btn"),
                        )
                        if (canDismissWithoutCompleting) {
                            IconButton(
                                onClick = onDismissWithoutCompleting,
                                modifier = Modifier.touchTarget().testTag("onboarding-close-btn"),
                            ) {
                                PosIcon(
                                    glyph = Glyph.CLOSE,
                                    description = posText(Res.string.pos_w18_onb_close_wizard_en, Res.string.pos_w18_onb_close_wizard_ar),
                                    tint = Muted,
                                )
                            }
                        }
                    }
                }
            }

            // Main Centered Scrollable Wizard Canvas
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 20.dp)
                        .spotlightAnchor(TrainingAnchorIds.ONBOARDING_WIZARD_CARD),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = posText(
                                Res.string.pos_w18_onb_welcome_title_en,
                                Res.string.pos_w18_onb_welcome_title_ar,
                                cleanBranchName,
                            ),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                        )
                        Text(
                            text = posText(
                                Res.string.pos_w18_onb_welcome_sub_en,
                                Res.string.pos_w18_onb_welcome_sub_ar,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Muted,
                        )
                    }

                    PosWizardStepper(
                        steps = stepLabels,
                        currentStepIndex = currentStepIndex,
                    )

                    when (currentStep) {
                        OwnerOnboardingStep.MODE -> {
                            PosCard(
                                padding = PaddingValues(20.dp),
                                modifier = Modifier
                                    .testTag("onboarding-step-mode")
                                    .spotlightAnchor(TrainingAnchorIds.ONBOARDING_STEP_MODE),
                            ) {
                                CardHeading(
                                    title = posText(Res.string.pos_w18_onb_step1_title_en, Res.string.pos_w18_onb_step1_title_ar),
                                    subtitle = posText(Res.string.pos_w18_onb_step1_sub_en, Res.string.pos_w18_onb_step1_sub_ar),
                                )
                                OperatingModeOptionCard(
                                    title = posText(Res.string.pos_w18_onb_mode_solo_title_en, Res.string.pos_w18_onb_mode_solo_title_ar),
                                    tagline = posText(Res.string.pos_w18_onb_mode_solo_tagline_en, Res.string.pos_w18_onb_mode_solo_tagline_ar),
                                    description = posText(Res.string.pos_w18_onb_mode_solo_desc_en, Res.string.pos_w18_onb_mode_solo_desc_ar),
                                    glyph = Glyph.PERSON,
                                    selected = selectedMode == LocalBranchOperatingMode.SOLO,
                                    enabled = true,
                                    onClick = { selectedMode = LocalBranchOperatingMode.SOLO },
                                    modifier = Modifier.testTag("onboarding-mode-solo"),
                                )
                                OperatingModeOptionCard(
                                    title = posText(Res.string.pos_w18_onb_mode_team_title_en, Res.string.pos_w18_onb_mode_team_title_ar),
                                    tagline = posText(Res.string.pos_w18_onb_mode_team_tagline_en, Res.string.pos_w18_onb_mode_team_tagline_ar),
                                    description = posText(Res.string.pos_w18_onb_mode_team_desc_en, Res.string.pos_w18_onb_mode_team_desc_ar),
                                    glyph = Glyph.DEVICES,
                                    selected = selectedMode == LocalBranchOperatingMode.TEAM,
                                    enabled = true,
                                    onClick = { selectedMode = LocalBranchOperatingMode.TEAM },
                                    modifier = Modifier.testTag("onboarding-mode-team"),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    PosPrimaryButton(
                                        text = posText(Res.string.pos_w18_onb_continue_btn_en, Res.string.pos_w18_onb_continue_btn_ar),
                                        glyph = Glyph.ARROW_FORWARD,
                                        enabled = setupView.work == null && !finishingOnboarding,
                                        onClick = {
                                            if (setupView.work != null || currentStep != OwnerOnboardingStep.MODE) return@PosPrimaryButton
                                            localSetupController.setBranchOperatingMode(selectedMode)
                                            currentStep = OwnerOnboardingStep.CASH
                                        },
                                        modifier = Modifier.testTag("onboarding-step1-continue"),
                                    )
                                }
                            }
                        }

                        OwnerOnboardingStep.CASH -> {
                            PosCard(
                                padding = PaddingValues(20.dp),
                                modifier = Modifier
                                    .testTag("onboarding-step-cash")
                                    .spotlightAnchor(TrainingAnchorIds.ONBOARDING_STEP_CASH),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    CardHeading(
                                        title = posText(Res.string.pos_w18_onb_step2_title_en, Res.string.pos_w18_onb_step2_title_ar),
                                        subtitle = posText(Res.string.pos_w18_onb_step2_sub_en, Res.string.pos_w18_onb_step2_sub_ar),
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (!cashSnapshot.loading) {
                                        StatusPill(
                                            text = if (cashSnapshot.cashVerified) {
                                                posText(Res.string.pos_w18_onb_cash_verified_pill_en, Res.string.pos_w18_onb_cash_verified_pill_ar)
                                            } else {
                                                posText(Res.string.pos_w18_onb_cash_needs_verify_pill_en, Res.string.pos_w18_onb_cash_needs_verify_pill_ar)
                                            },
                                            caution = !cashSnapshot.cashVerified,
                                        )
                                    }
                                }

                                PosFixedProgressSlot(visible = cashSnapshot.loading || cashVerifying)

                                if (cashSnapshot.loading) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = PrimaryEmerald)
                                        Text(
                                            text = posText(Res.string.pos_w18_onb_cash_loading_en, Res.string.pos_w18_onb_cash_loading_ar),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Muted,
                                        )
                                    }
                                } else {
                                    if (cashSnapshot.drawers.isNotEmpty()) {
                                        val primaryDrawer = sanitizeDisplayTitle(
                                            language.text(cashSnapshot.drawers.first().title),
                                            defaultDrawerFallback,
                                        )
                                        Surface(
                                            color = Mint,
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(1.dp, tokens.status.success.action.copy(alpha = 0.35f)),
                                            modifier = Modifier.fillMaxWidth().testTag("onboarding-existing-drawer-summary"),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                PosIcon(Glyph.CHECK_CIRCLE, tint = PrimaryEmerald, size = 22.dp)
                                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text(
                                                        text = primaryDrawer,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = TextPrimary,
                                                    )
                                                    Text(
                                                        text = posText(
                                                            Res.string.pos_w18_onb_drawer_count_note_en,
                                                            Res.string.pos_w18_onb_drawer_count_note_ar,
                                                            language.digits(cashSnapshot.drawers.size.toString()),
                                                        ),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = Muted,
                                                    )
                                                }
                                            }
                                        }
                                        PosCheckboxRow(
                                            label = posText(Res.string.pos_w18_onb_add_another_drawer_check_en, Res.string.pos_w18_onb_add_another_drawer_check_ar),
                                            checked = addAnotherDrawer,
                                            onCheckedChange = {
                                                addAnotherDrawer = it
                                                cashError = null
                                            },
                                            enabled = !cashVerifying,
                                            modifier = Modifier.testTag("onboarding-add-another-drawer-toggle"),
                                        )
                                        if (addAnotherDrawer) {
                                            PosTextField(
                                                value = newDrawerName,
                                                label = posText(Res.string.pos_w18_onb_new_drawer_name_label_en, Res.string.pos_w18_onb_new_drawer_name_label_ar),
                                                onChange = {
                                                    newDrawerName = it
                                                    newDrawerNameUserEdited = true
                                                    cashError = null
                                                },
                                                enabled = !cashVerifying,
                                                maxLength = 64,
                                            )
                                        }
                                    } else {
                                        PosTextField(
                                            value = drawerName,
                                            label = posText(Res.string.pos_w18_onb_drawer_name_label_en, Res.string.pos_w18_onb_drawer_name_label_ar),
                                            onChange = {
                                                drawerName = it
                                                drawerNameUserEdited = true
                                                cashError = null
                                            },
                                            enabled = !cashVerifying,
                                            maxLength = 64,
                                        )
                                    }
                                    cashSnapshot.safes.firstOrNull()?.let { existingSafe ->
                                        val cleanSafe = sanitizeDisplayTitle(language.text(existingSafe.title), defaultSafeFallback)
                                        Notice(
                                            text = posText(
                                                Res.string.pos_w18_onb_safe_existing_note_en,
                                                Res.string.pos_w18_onb_safe_existing_note_ar,
                                                cleanSafe,
                                            ),
                                            info = true,
                                        )
                                    } ?: run {
                                        PosCheckboxRow(
                                            label = posText(Res.string.pos_w18_onb_add_safe_check_en, Res.string.pos_w18_onb_add_safe_check_ar),
                                            checked = addSafe,
                                            onCheckedChange = {
                                                addSafe = it
                                                cashError = null
                                            },
                                            enabled = !cashVerifying,
                                        )
                                        if (addSafe) {
                                            PosTextField(
                                                value = safeName,
                                                label = posText(Res.string.pos_w18_onb_safe_name_label_en, Res.string.pos_w18_onb_safe_name_label_ar),
                                                onChange = {
                                                    safeName = it
                                                    safeNameUserEdited = true
                                                    cashError = null
                                                },
                                                enabled = !cashVerifying,
                                                maxLength = 64,
                                            )
                                        }
                                    }
                                }

                                if (cashVerifying) {
                                    Text(
                                        text = posText(Res.string.pos_w18_onb_cash_verifying_en, Res.string.pos_w18_onb_cash_verifying_ar),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Muted,
                                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                    )
                                }

                                val displayedCashError = cashError ?: if (cashSnapshot.readFailed) {
                                    posLocalText(Res.string.pos_w18_onb_cash_failed_en, Res.string.pos_w18_onb_cash_failed_ar)
                                } else null
                                displayedCashError?.let { err ->
                                    Notice(
                                        text = language.text(err),
                                        caution = true,
                                        code = "POS-ONB-001",
                                        screen = "owner.onboarding.cash",
                                    )
                                }

                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    PosSecondaryButton(
                                        text = posText(Res.string.pos_w18_onb_back_btn_en, Res.string.pos_w18_onb_back_btn_ar),
                                        glyph = Glyph.ARROW_BACK,
                                        enabled = !cashVerifying,
                                        onClick = { currentStep = OwnerOnboardingStep.MODE },
                                    )
                                    if (displayedCashError != null) {
                                        PosSecondaryButton(
                                            text = posText(Res.string.pos_w18_onb_retry_btn_en, Res.string.pos_w18_onb_retry_btn_ar),
                                            glyph = Glyph.REFRESH,
                                            enabled = !cashVerifying && !cashSnapshot.loading,
                                            onClick = {
                                                cashError = null
                                                cashReloadNonce += 1
                                            },
                                        )
                                    }
                                    Spacer(Modifier.weight(1f))
                                    PosPrimaryButton(
                                        text = posText(Res.string.pos_w18_onb_cash_confirm_btn_en, Res.string.pos_w18_onb_cash_confirm_btn_ar),
                                        glyph = Glyph.CHECK_CIRCLE,
                                        enabled = !cashSnapshot.loading && !cashVerifying,
                                        onClick = ::confirmAndVerifyCashSetup,
                                        modifier = Modifier.testTag("onboarding-step2-verify"),
                                    )
                                }
                            }
                        }

                        OwnerOnboardingStep.SUPPLIER -> {
                            PosCard(
                                padding = PaddingValues(20.dp),
                                modifier = Modifier
                                    .testTag("onboarding-step-supplier")
                                    .spotlightAnchor(TrainingAnchorIds.ONBOARDING_STEP_SUPPLIER),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    CardHeading(
                                        title = posText(Res.string.pos_w18_onb_step3_title_en, Res.string.pos_w18_onb_step3_title_ar),
                                        subtitle = posText(Res.string.pos_w18_onb_step3_sub_en, Res.string.pos_w18_onb_step3_sub_ar),
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (!supplierSnapshot.loading && supplierSnapshot.activeSuppliers.isNotEmpty()) {
                                        StatusPill(
                                            text = posText(
                                                Res.string.pos_w18_onb_supplier_ready_pill_en,
                                                Res.string.pos_w18_onb_supplier_ready_pill_ar,
                                            ),
                                        )
                                    }
                                }

                                PosFixedProgressSlot(visible = supplierSnapshot.loading || creatingDefaultSupplier)

                                supplierSuccessBanner?.let { banner ->
                                    DismissibleSuccessBanner(
                                        text = language.text(banner),
                                        onDismiss = { supplierSuccessBanner = null },
                                    )
                                }

                                if (supplierSnapshot.loading) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = PrimaryEmerald)
                                        Text(
                                            text = posText(Res.string.pos_w18_onb_supplier_loading_en, Res.string.pos_w18_onb_supplier_loading_ar),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Muted,
                                        )
                                    }
                                } else if (supplierSnapshot.activeSuppliers.isNotEmpty()) {
                                    val firstSupplier = sanitizeDisplayTitle(
                                        language.text(supplierSnapshot.activeSuppliers.first()),
                                        defaultSupplierFallback,
                                    )
                                    Surface(
                                        color = Mint,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, tokens.status.success.action.copy(alpha = 0.35f)),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            PosIcon(Glyph.CHECK_CIRCLE, tint = PrimaryEmerald, size = 22.dp)
                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(
                                                    text = firstSupplier,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = TextPrimary,
                                                )
                                                Text(
                                                    text = posText(
                                                        Res.string.pos_w18_onb_supplier_count_note_en,
                                                        Res.string.pos_w18_onb_supplier_count_note_ar,
                                                        language.digits(supplierSnapshot.activeSuppliers.size.toString()),
                                                    ),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = Muted,
                                                )
                                            }
                                        }
                                    }
                                } else if (!supplierSnapshot.readFailed) {
                                    Surface(
                                        color = tokens.surface.sunken,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, Outline),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Text(
                                                text = posText(Res.string.pos_w18_onb_supplier_empty_title_en, Res.string.pos_w18_onb_supplier_empty_title_ar),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = TextPrimary,
                                            )
                                            Text(
                                                text = posText(Res.string.pos_w18_onb_supplier_empty_sub_en, Res.string.pos_w18_onb_supplier_empty_sub_ar),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Muted,
                                            )
                                            PosPrimaryButton(
                                                text = posText(
                                                    Res.string.pos_w18_onb_create_default_supplier_btn_en,
                                                    Res.string.pos_w18_onb_create_default_supplier_btn_ar,
                                                ),
                                                glyph = Glyph.PLUS,
                                                enabled = !creatingDefaultSupplier,
                                                onClick = { createDefaultSupplierNow(advanceOnSuccess = false) },
                                                modifier = Modifier.testTag("onboarding-create-default-supplier"),
                                            )
                                        }
                                    }
                                }

                                if (creatingDefaultSupplier) {
                                    Text(
                                        text = posText(Res.string.pos_w18_onb_creating_supplier_en, Res.string.pos_w18_onb_creating_supplier_ar),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Muted,
                                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                    )
                                }

                                val displayedSupplierError = supplierError ?: if (supplierSnapshot.readFailed) {
                                    posLocalText(Res.string.pos_w18_onb_supplier_read_failed_en, Res.string.pos_w18_onb_supplier_read_failed_ar)
                                } else null
                                displayedSupplierError?.let { err ->
                                    Notice(
                                        text = language.text(err),
                                        caution = true,
                                        code = "POS-ONB-002",
                                        screen = "owner.onboarding.supplier",
                                    )
                                }

                                TextButton(
                                    onClick = { customSupplierOpen = !customSupplierOpen },
                                    enabled = !creatingDefaultSupplier,
                                    modifier = Modifier.touchTarget(),
                                ) {
                                    Text(
                                        if (customSupplierOpen) {
                                            posText(Res.string.pos_w18_onb_hide_custom_supplier_toggle_en, Res.string.pos_w18_onb_hide_custom_supplier_toggle_ar)
                                        } else {
                                            posText(Res.string.pos_w18_onb_add_custom_supplier_toggle_en, Res.string.pos_w18_onb_add_custom_supplier_toggle_ar)
                                        },
                                    )
                                }

                                if (customSupplierOpen) {
                                    Surface(
                                        color = tokens.surface.sunken,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, Outline),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Box(Modifier.fillMaxWidth().padding(14.dp)) {
                                            LocalQuickAddSupplierForm(
                                                runtime = runtime,
                                                token = token,
                                                preferredFormVersion = supplierSnapshot.supplierCreateVersion,
                                                onSupplierCreated = { createdName ->
                                                    customSupplierOpen = false
                                                    supplierError = null
                                                    supplierSuccessBanner = LocalText(
                                                        english = posResolvedText(
                                                            AppLanguage.ENGLISH,
                                                            Res.string.pos_w18_onb_supplier_created_ok_en,
                                                            Res.string.pos_w18_onb_supplier_created_ok_ar,
                                                            createdName.english,
                                                        ),
                                                        arabic = posResolvedText(
                                                            AppLanguage.ARABIC,
                                                            Res.string.pos_w18_onb_supplier_created_ok_en,
                                                            Res.string.pos_w18_onb_supplier_created_ok_ar,
                                                            createdName.arabic.ifBlank { createdName.english },
                                                        ),
                                                    )
                                                    runtime.notifyBranchDataMutated()
                                                    supplierReloadNonce += 1
                                                },
                                                onPendingRecovery = {
                                                    runtime.notifyPendingChanged()
                                                },
                                                onClose = { customSupplierOpen = false },
                                            )
                                        }
                                    }
                                }

                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    PosSecondaryButton(
                                        text = posText(Res.string.pos_w18_onb_back_btn_en, Res.string.pos_w18_onb_back_btn_ar),
                                        glyph = Glyph.ARROW_BACK,
                                        enabled = !creatingDefaultSupplier,
                                        onClick = { currentStep = OwnerOnboardingStep.CASH },
                                    )
                                    if (displayedSupplierError != null) {
                                        PosSecondaryButton(
                                            text = posText(Res.string.pos_w18_onb_retry_btn_en, Res.string.pos_w18_onb_retry_btn_ar),
                                            glyph = Glyph.REFRESH,
                                            enabled = !creatingDefaultSupplier && !supplierSnapshot.loading,
                                            onClick = {
                                                supplierError = null
                                                supplierReloadNonce += 1
                                            },
                                        )
                                    }
                                    Spacer(Modifier.weight(1f))
                                    val isSoloMode = selectedMode == LocalBranchOperatingMode.SOLO
                                    val hasActiveSuppliers = supplierSnapshot.activeSuppliers.isNotEmpty()
                                    val primaryLabel = when {
                                        hasActiveSuppliers && isSoloMode -> posText(
                                            Res.string.pos_w18_onb_finish_open_cashier_btn_en,
                                            Res.string.pos_w18_onb_finish_open_cashier_btn_ar,
                                        )
                                        hasActiveSuppliers -> posText(
                                            Res.string.pos_w18_onb_keep_default_continue_btn_en,
                                            Res.string.pos_w18_onb_keep_default_continue_btn_ar,
                                        )
                                        isSoloMode -> posText(
                                            Res.string.pos_w18_onb_create_supplier_finish_btn_en,
                                            Res.string.pos_w18_onb_create_supplier_finish_btn_ar,
                                        )
                                        else -> posText(
                                            Res.string.pos_w18_onb_create_supplier_continue_btn_en,
                                            Res.string.pos_w18_onb_create_supplier_continue_btn_ar,
                                        )
                                    }
                                    PosPrimaryButton(
                                        text = primaryLabel,
                                        glyph = if (isSoloMode) Glyph.CHECK_CIRCLE else Glyph.ARROW_FORWARD,
                                        enabled = !supplierSnapshot.loading && !creatingDefaultSupplier && !supplierSnapshot.readFailed,
                                        onClick = {
                                            if (hasActiveSuppliers) {
                                                if (isSoloMode) {
                                                    finishOnboarding()
                                                } else {
                                                    currentStep = OwnerOnboardingStep.TEAM
                                                }
                                            } else {
                                                createDefaultSupplierNow(advanceOnSuccess = true)
                                            }
                                        },
                                        modifier = Modifier.testTag("onboarding-step3-continue"),
                                    )
                                }
                            }
                        }

                        OwnerOnboardingStep.TEAM -> {
                            PosCard(
                                padding = PaddingValues(20.dp),
                                modifier = Modifier
                                    .testTag("onboarding-step-team")
                                    .spotlightAnchor(TrainingAnchorIds.ONBOARDING_STEP_TEAM),
                            ) {
                                CardHeading(
                                    title = posText(Res.string.pos_w18_onb_step4_title_en, Res.string.pos_w18_onb_step4_title_ar),
                                    subtitle = posText(Res.string.pos_w18_onb_step4_sub_en, Res.string.pos_w18_onb_step4_sub_ar),
                                )

                                Surface(
                                    color = tokens.surface.sunken,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, Outline),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            PosIcon(Glyph.DEVICES, tint = tokens.brand.action, size = 22.dp)
                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(
                                                    text = posText(Res.string.pos_w18_onb_pair_card_title_en, Res.string.pos_w18_onb_pair_card_title_ar),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = TextPrimary,
                                                )
                                                Text(
                                                    text = posText(Res.string.pos_w18_onb_pair_card_sub_en, Res.string.pos_w18_onb_pair_card_sub_ar),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = Muted,
                                                )
                                            }
                                        }
                                        PosSecondaryButton(
                                            text = posText(Res.string.pos_w18_onb_pair_device_btn_en, Res.string.pos_w18_onb_pair_device_btn_ar),
                                            glyph = Glyph.DEVICES,
                                            enabled = !setupView.locked && setupView.work == null,
                                            onClick = {
                                                pairingJourney.openMaster()
                                                localSetupController.openFreshDevicePairing()
                                                pairModalOpen = true
                                            },
                                            modifier = Modifier.testTag("onboarding-pair-device-btn"),
                                        )
                                    }
                                }

                                val activePendingRegs = setupView.pendingEmployeeRegistrations.filter {
                                    it.status == LocalSelfRegistrationStatus.PENDING
                                }
                                if (activePendingRegs.isNotEmpty()) {
                                    MasterPendingEmployeeApprovalsCard(
                                        pending = setupView.pendingEmployeeRegistrations,
                                        enabled = !setupView.locked && setupView.work == null,
                                        onApprove = { reqId, actions ->
                                            teamActivityOccurred = true
                                            localSetupController.approvePendingEmployeeRegistration(reqId, actions)
                                        },
                                        onReject = { reqId ->
                                            localSetupController.rejectPendingEmployeeRegistration(reqId)
                                        },
                                        inCard = false,
                                    )
                                } else {
                                    Notice(
                                        text = posText(Res.string.pos_w18_onb_pending_none_note_en, Res.string.pos_w18_onb_pending_none_note_ar),
                                        info = true,
                                    )
                                }

                                HorizontalDivider(color = Outline)

                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    PosSecondaryButton(
                                        text = posText(Res.string.pos_w18_onb_back_btn_en, Res.string.pos_w18_onb_back_btn_ar),
                                        glyph = Glyph.ARROW_BACK,
                                        onClick = { currentStep = OwnerOnboardingStep.SUPPLIER },
                                    )
                                    Spacer(Modifier.weight(1f))
                                    PosPrimaryButton(
                                        text = if (teamActivityOccurred) {
                                            posText(Res.string.pos_w18_onb_finish_open_cashier_btn_en, Res.string.pos_w18_onb_finish_open_cashier_btn_ar)
                                        } else {
                                            posText(Res.string.pos_w18_onb_skip_open_cashier_btn_en, Res.string.pos_w18_onb_skip_open_cashier_btn_ar)
                                        },
                                        glyph = Glyph.CHECK_CIRCLE,
                                        enabled = !finishingOnboarding && setupView.work == null,
                                        onClick = ::finishOnboarding,
                                        modifier = Modifier.testTag("onboarding-finish-btn"),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Inline Guided Pairing Modal for Step 4
    if (pairModalOpen) {
        val dismissPairModal: () -> Unit = {
            if (setupView.work == null) {
                pairingJourney.reset()
                if (setupView.phase == LocalSetupPhase.FRESH_DEVICE_PAIRING) {
                    localSetupController.closeFreshDevicePairing()
                }
                pairModalOpen = false
                localSetupController.refreshPendingEmployeeRegistrations()
            }
        }
        PosModalSheet(
            visible = true,
            onDismissRequest = dismissPairModal,
            title = posText(Res.string.pos_w17_adm_pair_sheet_title_en, Res.string.pos_w17_adm_pair_sheet_title_ar),
            subtitle = posText(Res.string.pos_w17_adm_pair_sheet_sub_en, Res.string.pos_w17_adm_pair_sheet_sub_ar),
            maxDialogWidth = 760.dp,
        ) {
            GuidedPairing(
                controller = localSetupController,
                view = setupView,
                journey = pairingJourney,
                language = language,
                change = runtime::changeLanguage,
                modifier = Modifier.fillMaxWidth(),
                back = dismissPairModal,
                permission = true,
                requestPermission = null,
                openRegister = null,
                embeddedInSheet = true,
            )
        }
    }
}
