package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.ui.PosBackHandler
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.CanvasBg
import com.ukkera.pos.app.ui.CardHeading
import com.ukkera.pos.app.ui.Glyph
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.Mint
import com.ukkera.pos.app.ui.Muted
import com.ukkera.pos.app.ui.Notice
import com.ukkera.pos.app.ui.Outline
import com.ukkera.pos.app.ui.PosActionCardGroup
import com.ukkera.pos.app.ui.PosActionRow
import com.ukkera.pos.app.ui.PosCard
import com.ukkera.pos.app.ui.PosIcon
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.PosSecondaryButton
import com.ukkera.pos.app.ui.PosTestTags
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.app.ui.PosTopAppBar
import com.ukkera.pos.app.ui.PosTopBarPillButton
import com.ukkera.pos.app.ui.PrimaryEmerald
import com.ukkera.pos.app.ui.TextPrimary
import com.ukkera.pos.app.ui.spotlightAnchor
import com.ukkera.pos.app.ui.touchTarget
import com.ukkera.pos.app.training.TrainingAnchorIds
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText
import com.ukkera.pos.app.ui.posResolvedText

/** Connection presentation only, never a native-owner, employee or master admission. */
public enum class LocalSetupConnectionPhase { DETACHED, CONNECTING, ATTACHED, UNAVAILABLE }

/** Both real entry journeys remain available; selecting a route creates no company/account. */
@Composable
public fun LocalEntryScreen(
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    onSetup: () -> Unit,
    onEmployee: () -> Unit,
    onTrainingEmployee: (() -> Unit)? = null,
    onMasterService: (() -> Unit)? = null,
    clientOnlyMode: Boolean = false,
    onDemo: (() -> Unit)? = null,
) {
    EntryLayout(language, onLanguageChange) {
        PosCard {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(color = Mint, shape = RoundedCornerShape(12.dp)) {
                    PosIcon(Glyph.PERSON, tint = PrimaryEmerald, modifier = Modifier.padding(10.dp).size(20.dp))
                }
                CardHeading(
                    title = posText(Res.string.pos_setup_open_register_card_title_en, Res.string.pos_setup_open_register_card_title_ar),
                    subtitle = posText(Res.string.pos_setup_open_your_register_orders_cash_drawe_en, Res.string.pos_setup_open_your_register_orders_cash_drawe_ar),
                )
            }
            PosPrimaryButton(
                text = posText(Res.string.pos_setup_employee_sign_in_en, Res.string.pos_setup_employee_sign_in_ar),
                onClick = onEmployee,
                glyph = Glyph.PERSON,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(PosTestTags.LOCAL_ENTRY_EMPLOYEE_SIGN_IN_BUTTON)
                    .spotlightAnchor(TrainingAnchorIds.ENTRY_EMPLOYEE_SIGN_IN),
            )
        }

        PosActionCardGroup(
            headerTitle = posText(Res.string.pos_setup_station_setup_en, Res.string.pos_setup_station_setup_ar),
        ) {
            onMasterService?.let { masterAction ->
                PosActionRow(
                    title = posResolvedText(language, Res.string.pos_setup_set_up_or_manage_this_pc_as_master_en, Res.string.pos_setup_set_up_or_manage_this_pc_as_master_ar),
                    subtitle = posResolvedText(language, Res.string.pos_setup_create_your_store_manage_staff_and_p_en, Res.string.pos_setup_create_your_store_manage_staff_and_p_ar),
                    glyph = Glyph.SHIELD,
                    accent = true,
                    onClick = masterAction,
                    modifier = Modifier.spotlightAnchor(TrainingAnchorIds.ENTRY_MASTER_SETUP),
                )
                HorizontalDivider(color = Outline, modifier = Modifier.padding(start = 66.dp))
            }
            PosActionRow(
                title = if (clientOnlyMode) {
                    posText(Res.string.pos_setup_register_device_en, Res.string.pos_setup_register_device_ar)
                } else {
                    posText(Res.string.pos_setup_branch_setup_en, Res.string.pos_setup_branch_setup_ar)
                },
                subtitle = if (clientOnlyMode) {
                    posText(Res.string.pos_setup_register_device_sub_en, Res.string.pos_setup_register_device_sub_ar)
                } else {
                    posText(Res.string.pos_setup_set_up_a_new_store_on_this_device_or_en, Res.string.pos_setup_set_up_a_new_store_on_this_device_or_ar)
                },
                glyph = Glyph.SETTINGS,
                onClick = onSetup,
                modifier = Modifier.spotlightAnchor(TrainingAnchorIds.ENTRY_BRANCH_SETUP),
            )
        }

        (onTrainingEmployee ?: onDemo)?.let { demoAction ->
            PosActionCardGroup {
                PosActionRow(
                    title = posResolvedText(language, Res.string.pos_w17_shell_guided_training_title_en, Res.string.pos_w17_shell_guided_training_title_ar),
                    subtitle = posResolvedText(language, Res.string.pos_w17_shell_guided_training_sub_en, Res.string.pos_w17_shell_guided_training_sub_ar),
                    glyph = Glyph.BOOK_OPEN,
                    accent = true,
                    onClick = demoAction,
                    modifier = Modifier
                        .testTag(PosTestTags.ENTRY_GUIDED_TRAINING_BUTTON)
                        .spotlightAnchor(TrainingAnchorIds.ENTRY_GUIDED_TRAINING),
                )
            }
        }
    }
}

/** An unavailable binding cannot become an empty/new installation or a restart-success claim. */
@Composable
public fun LocalSetupConnectionScreen(
    phase: LocalSetupConnectionPhase,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    onRetry: (() -> Unit)? = null,
    onBack: () -> Unit,
    diagnostics: LocalMasterStartupDiagnostics? = null,
    onRunAutoFix: (() -> Unit)? = null,
) {
    PosBackHandler(onBack)
    EntryLayout(language, onLanguageChange) {
        PosCard {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(color = Mint, shape = RoundedCornerShape(12.dp)) {
                    PosIcon(
                        if (phase == LocalSetupConnectionPhase.CONNECTING) Glyph.REFRESH else Glyph.WARNING,
                        tint = PrimaryEmerald,
                        modifier = Modifier.padding(10.dp).size(22.dp),
                    )
                }
                CardHeading(
                    title = posText(Res.string.pos_setup_local_setup_connection_en, Res.string.pos_setup_local_setup_connection_ar),
                    subtitle = (if (phase == LocalSetupConnectionPhase.CONNECTING) posText(Res.string.pos_setup_checking_this_device_s_setup_control_en, Res.string.pos_setup_checking_this_device_s_setup_control_ar) else posText(Res.string.pos_setup_setup_service_unavailable_on_this_st_en, Res.string.pos_setup_setup_service_unavailable_on_this_st_ar)),
                )
            }
            if (phase == LocalSetupConnectionPhase.CONNECTING) {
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
                        posText(Res.string.pos_setup_connecting_to_this_device_s_setup_se_en, Res.string.pos_setup_connecting_to_this_device_s_setup_se_ar),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            } else {
                if (diagnostics != null) {
                    MasterStartupDiagnosticsCard(
                        diagnostics = diagnostics,
                        onRunAutoFix = onRunAutoFix,
                    )
                } else {
                    Notice(
                        posText(Res.string.pos_setup_the_original_setup_controller_is_not_en, Res.string.pos_setup_the_original_setup_controller_is_not_ar),
                        caution = true, code = "POS-ENT-001", screen = "entry.screen")
                }
                if (onRetry != null) {
                    PosPrimaryButton(
                        text = posText(Res.string.pos_setup_reconnect_to_setup_en, Res.string.pos_setup_reconnect_to_setup_ar),
                        onClick = onRetry,
                        glyph = Glyph.REFRESH,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text(
                        posText(Res.string.pos_setup_this_process_does_not_have_an_instal_en, Res.string.pos_setup_this_process_does_not_have_an_instal_ar),
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                    )
                }
            }
            PosSecondaryButton(
                text = posText(Res.string.pos_setup_back_to_device_choices_en, Res.string.pos_setup_back_to_device_choices_ar),
                onClick = onBack,
                glyph = Glyph.BACK,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun EntryLayout(
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalAppLanguage provides language, LocalLayoutDirection provides language.direction) {
        PosTheme {
            Surface(Modifier.fillMaxSize(), color = CanvasBg) {
                Column(Modifier.fillMaxSize()) {
                    PosTopAppBar(
                        title = posText(Res.string.pos_setup_ukkera_pos_en, Res.string.pos_setup_ukkera_pos_ar),
                        subtitle = posText(Res.string.pos_setup_local_branch_station_en, Res.string.pos_setup_local_branch_station_ar),
                        showBrandMark = true,
                        actions = {
                            PosTopBarPillButton(
                                text = if (language == AppLanguage.ENGLISH) "العربية" else "English",
                                onClick = { onLanguageChange(language.toggle()) },
                            )
                        },
                    )
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .imePadding()
                            .padding(horizontal = 16.dp, vertical = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            content()
                        }
                    }
                }
            }
        }
    }
}

