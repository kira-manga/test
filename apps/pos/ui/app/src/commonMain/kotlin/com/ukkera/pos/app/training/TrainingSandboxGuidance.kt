package com.ukkera.pos.app.training

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.BilingualRtlFormatting
import com.ukkera.pos.app.ui.CardHeading
import com.ukkera.pos.app.ui.Glyph
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.LocalSpotlightRegistry
import com.ukkera.pos.app.ui.LocalUkkeraTokens
import com.ukkera.pos.app.ui.Mint
import com.ukkera.pos.app.ui.Muted
import com.ukkera.pos.app.ui.Notice
import com.ukkera.pos.app.ui.OnMint
import com.ukkera.pos.app.ui.Outline
import com.ukkera.pos.app.ui.PosCard
import com.ukkera.pos.app.ui.PosChip
import com.ukkera.pos.app.ui.PosIcon
import com.ukkera.pos.app.ui.PosModalSheet
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.PosSecondaryButton
import com.ukkera.pos.app.ui.PosSpotlightOverlay
import com.ukkera.pos.app.ui.PrimaryEmerald
import com.ukkera.pos.app.ui.StatusPill
import com.ukkera.pos.app.ui.SurfaceWhite
import com.ukkera.pos.app.ui.TextPrimary
import com.ukkera.pos.app.ui.posText
import kotlinx.coroutines.delay

public object TrainingSandboxTestTags {
    public const val INTRO_MODAL: String = "training-sandbox-intro-modal"
    public const val INTRO_START_TOUR: String = "training-sandbox-intro-start-tour"
    public const val INTRO_SIMULATE_PAIRING: String = "training-sandbox-intro-simulate-pairing"
    public const val INTRO_PICK_MODULE: String = "training-sandbox-intro-pick-module"
    public const val INTRO_FREE_EXPLORE: String = "training-sandbox-intro-free-explore"
    public const val PAIRING_MODAL: String = "training-sandbox-pairing-modal"
    public const val PAIR_START_BUTTON: String = "training-sandbox-pair-start-btn"
    public const val PAIR_ACCEPT_BUTTON: String = "training-sandbox-pair-accept-btn"
    public const val RESET_DEMO_BUTTON: String = "training-sandbox-reset-demo-btn"
}

/**
 * Prominent non-blocking inline Welcome & Quick-Start card shown immediately at the top of
 * Practice Mode so new users know what to do right away while keeping the Sell grid and top bar
 * directly interactive.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun TrainingSandboxIntroCard(
    sandbox: TrainingSandboxEngine,
    onStartGuidedTour: () -> Unit,
    onOpenSimulatePairing: () -> Unit,
    onPickModule: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val state by sandbox.state.collectAsState()
    if (state.introDismissed) return
    val tokens = LocalUkkeraTokens.current

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(TrainingSandboxTestTags.INTRO_MODAL),
        color = tokens.brand.container,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, tokens.brand.containerBorder),
    ) {
        if (compact) {
            // Compact single-row strip on narrow/phone viewports so the product list stays
            // immediately reachable above the fold without pushing items off-screen.
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PosIcon(Glyph.BOOK_OPEN, tint = PrimaryEmerald, modifier = Modifier.size(16.dp))
                Text(
                    text = posText(Res.string.pos_w19_trn_intro_title_en, Res.string.pos_w19_trn_intro_title_ar),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = tokens.brand.onContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                PosChip(
                    selected = true,
                    onClick = {
                        sandbox.dismissIntro()
                        onStartGuidedTour()
                    },
                    label = posText(Res.string.pos_w19_trn_intro_start_tour_en, Res.string.pos_w19_trn_intro_start_tour_ar),
                    modifier = Modifier.testTag(TrainingSandboxTestTags.INTRO_START_TOUR),
                )
                IconButton(
                    onClick = { sandbox.dismissIntro() },
                    modifier = Modifier.testTag(TrainingSandboxTestTags.INTRO_FREE_EXPLORE),
                ) {
                    PosIcon(
                        glyph = Glyph.CLOSE,
                        description = posText(Res.string.pos_w19_trn_intro_explore_en, Res.string.pos_w19_trn_intro_explore_ar),
                        tint = tokens.brand.onContainer,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PosIcon(Glyph.BOOK_OPEN, tint = PrimaryEmerald, modifier = Modifier.size(16.dp))
                    Text(
                        text = posText(Res.string.pos_w19_trn_intro_title_en, Res.string.pos_w19_trn_intro_title_ar),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = tokens.brand.onContainer,
                    )
                }
                PosPrimaryButton(
                    text = posText(Res.string.pos_w19_trn_intro_start_tour_en, Res.string.pos_w19_trn_intro_start_tour_ar),
                    onClick = {
                        sandbox.dismissIntro()
                        onStartGuidedTour()
                    },
                    glyph = Glyph.PLAY,
                    modifier = Modifier.testTag(TrainingSandboxTestTags.INTRO_START_TOUR),
                )
                PosSecondaryButton(
                    text = posText(
                        Res.string.pos_w19_trns_intro_sim_master_btn_en,
                        Res.string.pos_w19_trns_intro_sim_master_btn_ar,
                    ),
                    onClick = {
                        sandbox.dismissIntro()
                        onOpenSimulatePairing()
                    },
                    glyph = Glyph.DEVICES,
                    modifier = Modifier.testTag(TrainingSandboxTestTags.INTRO_SIMULATE_PAIRING),
                )
                PosSecondaryButton(
                    text = posText(
                        Res.string.pos_w19_trns_intro_pick_module_btn_en,
                        Res.string.pos_w19_trns_intro_pick_module_btn_ar,
                    ),
                    onClick = {
                        sandbox.dismissIntro()
                        onPickModule()
                    },
                    glyph = Glyph.BOOK_OPEN,
                    modifier = Modifier.testTag(TrainingSandboxTestTags.INTRO_PICK_MODULE),
                )
                PosSecondaryButton(
                    text = posText(Res.string.pos_w19_trn_intro_explore_en, Res.string.pos_w19_trn_intro_explore_ar),
                    onClick = { sandbox.dismissIntro() },
                    glyph = Glyph.COMPASS,
                    modifier = Modifier.testTag(TrainingSandboxTestTags.INTRO_FREE_EXPLORE),
                )
            }
        }
    }
}

/**
 * Coordinates the inline Simulated Master & Pairing modal, local Training Hub sheet, and
 * Spotlight walkthrough overlay launched from [TrainingSandboxIntroCard].
 */
@Composable
public fun TrainingSandboxGuidanceHost(
    sandbox: TrainingSandboxEngine,
    currentArea: AppArea,
    pairingModalOpen: Boolean,
    onPairingModalOpenChange: (Boolean) -> Unit,
    tourController: TrainingTourController,
    onResetBasket: () -> Unit = {},
) {
    val language = LocalAppLanguage.current
    val registry = LocalSpotlightRegistry.current
    val tourState by tourController.state.collectAsState()

    // 1. Simulated Master Setup & Device Pairing Sheet (accessible from Intro or Setup/Devices)
    if (pairingModalOpen) {
        PosModalSheet(
            visible = true,
            onDismissRequest = { onPairingModalOpenChange(false) },
            title = posText(Res.string.pos_w19_trn_pair_title_en, Res.string.pos_w19_trn_pair_title_ar),
            subtitle = posText(Res.string.pos_w19_trn_pair_sub_en, Res.string.pos_w19_trn_pair_sub_ar),
            maxDialogWidth = 660.dp,
            modifier = Modifier.testTag(TrainingSandboxTestTags.PAIRING_MODAL),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SimulatedMasterAndPairingPanel(
                    sandbox = sandbox,
                    onResetDemo = {
                        sandbox.resetDemoData(keepIntroDismissed = true)
                        onResetBasket()
                    },
                )
            }
        }
    }

    // 2. Local Training Hub Sheet when user taps "Pick a Module"
    if (tourState.hubOpen) {
        TrainingHubSheet(
            visible = true,
            tourState = tourState,
            isLiveWorkspace = false,
            onDismiss = { tourController.closeHub() },
            onStartModule = { id -> tourController.startModule(id, readOnly = false) },
            onStartFullWalkthrough = { tourController.startFullWalkthrough(readOnly = false) },
        )
    }

    // 3. Local Spotlight Overlay when user taps "Start Guided Tour" from Intro
    val spotlightStepUi = buildSpotlightStepUi(
        state = tourState,
        registry = registry,
        language = language,
    )
    if (spotlightStepUi != null) {
        val viewport = registry.hostCoordinates?.takeIf { it.isAttached }?.size ?: IntSize(1280, 800)
        PosSpotlightOverlay(
            step = spotlightStepUi,
            registry = registry,
            viewportSize = viewport,
            onNext = { tourController.nextStep() },
            onBack = { tourController.previousStep() },
            onSkip = { tourController.skipTour() },
            onRestart = { tourController.restartModule() },
            bottomSafeInset = 16.dp,
        )
    }
}

/**
 * Reusable instant Simulated Master Launch + ~250ms Simulated Device Pairing + Solo/Team toggle
 * panel embedded in Training Setup, Devices, and the Intro Pairing Modal.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun SimulatedMasterAndPairingPanel(
    sandbox: TrainingSandboxEngine,
    modifier: Modifier = Modifier,
    onAnchorInteracted: ((String) -> Unit)? = null,
    onResetDemo: (() -> Unit)? = null,
) {
    val state by sandbox.state.collectAsState()
    val language = LocalAppLanguage.current

    // Simulated ~250ms discovery pulse: discovers virtual "Counter Tablet #2" cleanly without real Wi-Fi/mDNS.
    LaunchedEffect(state.pairingStage) {
        if (state.pairingStage == TrainingPairingStage.DISCOVERING) {
            delay(250L)
            sandbox.completeSimulatedDiscovery()
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Master status + instant simulated launch
        PosCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CardHeading(
                    title = posText(Res.string.pos_w19_trns_master_card_title_en, Res.string.pos_w19_trns_master_card_title_ar),
                    subtitle = language.text(state.storeName),
                    modifier = Modifier.weight(1f),
                )
                StatusPill(
                    text = if (state.masterLaunched) {
                        posText(Res.string.pos_w19_trns_master_online_pill_en, Res.string.pos_w19_trns_master_online_pill_ar)
                    } else {
                        posText(Res.string.pos_w19_trns_master_offline_pill_en, Res.string.pos_w19_trns_master_offline_pill_ar)
                    },
                )
            }
            Text(
                text = posText(Res.string.pos_w19_trns_master_launched_msg_en, Res.string.pos_w19_trns_master_launched_msg_ar),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PosPrimaryButton(
                    text = posText(Res.string.pos_w19_trns_launch_master_btn_en, Res.string.pos_w19_trns_launch_master_btn_ar),
                    onClick = {
                        sandbox.simulateMasterLaunch()
                        onAnchorInteracted?.invoke(TrainingAnchorIds.SETUP_CREATE_STORE)
                    },
                    glyph = Glyph.SHIELD,
                )
                PosChip(
                    selected = state.operatingMode == TrainingOperatingMode.SOLO,
                    onClick = {
                        sandbox.setOperatingMode(TrainingOperatingMode.SOLO)
                        onAnchorInteracted?.invoke(TrainingAnchorIds.SETTINGS_STORE_MODE)
                    },
                    label = posText(Res.string.pos_w18_trn_sandbox_solo_chip_en, Res.string.pos_w18_trn_sandbox_solo_chip_ar),
                )
                PosChip(
                    selected = state.operatingMode == TrainingOperatingMode.TEAM,
                    onClick = {
                        sandbox.setOperatingMode(TrainingOperatingMode.TEAM)
                        onAnchorInteracted?.invoke(TrainingAnchorIds.DEVICES_SOLO_MODE_SWITCH)
                    },
                    label = posText(Res.string.pos_w18_trn_sandbox_team_chip_en, Res.string.pos_w18_trn_sandbox_team_chip_ar),
                )
            }
        }

        // Simulated Pairing Card
        PosCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CardHeading(
                    title = posText(Res.string.pos_w19_trn_pair_title_en, Res.string.pos_w19_trn_pair_title_ar),
                    subtitle = posText(Res.string.pos_w19_trn_pair_sub_en, Res.string.pos_w19_trn_pair_sub_ar),
                    modifier = Modifier.weight(1f),
                )
                StatusPill(
                    text = posText(Res.string.pos_w19_trn_pair_badge_en, Res.string.pos_w19_trn_pair_badge_ar),
                    info = true,
                )
            }
            when (state.pairingStage) {
                TrainingPairingStage.IDLE -> {
                    PosPrimaryButton(
                        text = posText(Res.string.pos_w19_trns_pair_device_btn_en, Res.string.pos_w19_trns_pair_device_btn_ar),
                        onClick = {
                            sandbox.startSimulatedPairing()
                            onAnchorInteracted?.invoke(TrainingAnchorIds.DEVICES_PAIR_NEW)
                            onAnchorInteracted?.invoke(TrainingAnchorIds.SETUP_ADD_DEVICE)
                        },
                        glyph = Glyph.DEVICES,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(TrainingSandboxTestTags.PAIR_START_BUTTON),
                    )
                }
                TrainingPairingStage.DISCOVERING -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp, color = PrimaryEmerald)
                        Text(
                            text = posText(Res.string.pos_w19_trns_pair_discovering_en, Res.string.pos_w19_trns_pair_discovering_ar),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                        )
                    }
                }
                TrainingPairingStage.AWAITING_APPROVAL -> {
                    val pending = state.pendingPairingDevice
                    if (pending != null) {
                        Surface(
                            color = Mint,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = posText(
                                        Res.string.pos_w19_trns_pair_discovered_title_en,
                                        Res.string.pos_w19_trns_pair_discovered_title_ar,
                                        language.text(pending.name),
                                    ),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = OnMint,
                                )
                                Text(
                                    text = posText(Res.string.pos_w19_trns_pair_code_label_en, Res.string.pos_w19_trns_pair_code_label_ar),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = OnMint,
                                )
                                Text(
                                    text = BilingualRtlFormatting.isolateCode(language.digits(pending.matchCode)),
                                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                    color = PrimaryEmerald,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PosPrimaryButton(
                                text = posText(Res.string.pos_w19_trns_pair_accept_btn_en, Res.string.pos_w19_trns_pair_accept_btn_ar),
                                onClick = { sandbox.acceptSimulatedDevice() },
                                glyph = Glyph.CHECK_CIRCLE,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag(TrainingSandboxTestTags.PAIR_ACCEPT_BUTTON),
                            )
                            PosSecondaryButton(
                                text = posText(Res.string.pos_w19_trns_pair_cancel_btn_en, Res.string.pos_w19_trns_pair_cancel_btn_ar),
                                onClick = { sandbox.resetSimulatedPairing() },
                            )
                        }
                    }
                }
                TrainingPairingStage.CONNECTED -> {
                    Notice(
                        text = posText(Res.string.pos_w19_trn_pair_connected_en, Res.string.pos_w19_trn_pair_connected_ar),
                        info = true,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PosPrimaryButton(
                            text = posText(Res.string.pos_w19_trns_pair_device_btn_en, Res.string.pos_w19_trns_pair_device_btn_ar),
                            onClick = { sandbox.startSimulatedPairing() },
                            glyph = Glyph.DEVICES,
                        )
                        PosSecondaryButton(
                            text = posText(Res.string.pos_w19_trn_pair_reset_en, Res.string.pos_w19_trn_pair_reset_ar),
                            onClick = { sandbox.resetSimulatedPairing() },
                            glyph = Glyph.REFRESH,
                        )
                    }
                }
            }

            HorizontalDivider(color = Outline)
            Text(
                text = posText(
                    Res.string.pos_w19_trns_paired_devices_heading_en,
                    Res.string.pos_w19_trns_paired_devices_heading_ar,
                    language.digits(state.pairedDevices.size.toString()),
                ),
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.pairedDevices.forEach { device ->
                    Surface(
                        color = SurfaceWhite,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Outline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PosIcon(
                                glyph = if (device.isMaster) Glyph.SHIELD else Glyph.DEVICES,
                                tint = PrimaryEmerald,
                                modifier = Modifier.size(18.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = language.text(device.name),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary,
                                )
                                Text(
                                    text = if (device.isMaster) {
                                        posText(Res.string.pos_w19_trns_device_role_master_en, Res.string.pos_w19_trns_device_role_master_ar)
                                    } else {
                                        posText(Res.string.pos_w19_trns_device_role_client_en, Res.string.pos_w19_trns_device_role_client_ar)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Muted,
                                )
                            }
                            StatusPill(
                                text = posText(Res.string.pos_w19_trns_device_status_online_en, Res.string.pos_w19_trns_device_status_online_ar),
                            )
                        }
                    }
                }
            }
        }

        if (onResetDemo != null) {
            PosSecondaryButton(
                text = posText(Res.string.pos_w19_trns_reset_demo_btn_en, Res.string.pos_w19_trns_reset_demo_btn_ar),
                onClick = onResetDemo,
                glyph = Glyph.REFRESH,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(TrainingSandboxTestTags.RESET_DEMO_BUTTON),
            )
        }
    }
}
