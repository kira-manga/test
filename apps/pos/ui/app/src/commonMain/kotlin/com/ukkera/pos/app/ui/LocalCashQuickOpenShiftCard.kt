package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.CashShiftReadiness
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.QuickOpenCashShiftResult
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.ensureCashCustodianConfiguredUi
import com.ukkera.pos.app.executeQuickOpenCashShift
import com.ukkera.pos.app.localizeDrawerName
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.probeCashShiftReadiness
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.sanitizeOpeningFloatInput
import com.ukkera.pos.types.Currency
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Clean 1-click Open Shift Hero Card shown on the Drawer screen whenever the signed-in
 * operator does not currently have an active open shift. Displays only human-readable
 * drawer names (never raw UUIDs) and defaults opening cash to zero in branch currency.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalCashQuickOpenShiftCard(
    runtime: UkkeraRuntime,
    token: NavigationToken,
    readiness: CashShiftReadiness,
    branchCurrency: Currency,
    enabled: Boolean,
    onCompleted: (LocalText) -> Unit,
    onPendingRecovery: () -> Unit,
    onDrawerLabelOpened: (String) -> Unit = {},
    onRefresh: (() -> Unit)? = null,
) {
    var localReadinessOverride by remember(readiness) { mutableStateOf<CashShiftReadiness?>(null) }
    val effectiveReadiness = localReadinessOverride ?: readiness
    if (effectiveReadiness is CashShiftReadiness.OpenSession) return

    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val scope = rememberCoroutineScope()
    val effectiveCurrency = (effectiveReadiness as? CashShiftReadiness.ReadyToOpen)?.currency ?: branchCurrency
    val defaultFloat = remember(effectiveCurrency) { formatMoneyCanonical(0L, effectiveCurrency) }
    val defaultDrawerName = posText(
        Res.string.pos_w16_drawer_default_label_en,
        Res.string.pos_w16_drawer_default_label_ar,
    )

    var openingFloatInput by remember(effectiveCurrency) { mutableStateOf(defaultFloat) }
    var selectedDrawerId by remember(effectiveReadiness) {
        mutableStateOf((effectiveReadiness as? CashShiftReadiness.ReadyToOpen)?.defaultDrawer?.reference?.id)
    }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<LocalText?>(null) }

    val canConfigure = when (effectiveReadiness) {
        is CashShiftReadiness.NeedsDrawerSetup -> effectiveReadiness.canConfigure
        is CashShiftReadiness.NeedsCustodianSetup -> effectiveReadiness.canConfigure
        is CashShiftReadiness.AllDrawersInUse -> effectiveReadiness.canConfigure
        else -> false
    }

    val refreshWaitingState: () -> Unit = {
        if (!busy) {
            onRefresh?.invoke()
            val session = runtime.localSessionFor(token)
            if (session != null) {
                busy = true
                errorMessage = null
                scope.launch {
                    try {
                        val probed = probeCashShiftReadiness(
                            workflows = session.workflows,
                            fallbackCurrency = effectiveCurrency,
                            actorId = session.display.actorId,
                            language = language,
                        )
                        if (probed is CashShiftReadiness.OpenSession) {
                            onCompleted(
                                posLocalText(
                                    Res.string.pos_w15_cash_quick_opened_success_en,
                                    Res.string.pos_w15_cash_quick_opened_success_ar,
                                ),
                            )
                        } else {
                            localReadinessOverride = probed
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } finally {
                        busy = false
                    }
                }
            }
        }
    }

    // Calm plain 1-sentence waiting card for cashiers without setup permissions or when all drawers are busy
    if (effectiveReadiness is CashShiftReadiness.Unavailable ||
        ((effectiveReadiness is CashShiftReadiness.AllDrawersInUse ||
            effectiveReadiness is CashShiftReadiness.NeedsDrawerSetup ||
            effectiveReadiness is CashShiftReadiness.NeedsCustodianSetup) && !canConfigure)
    ) {
        val (title, body) = when (effectiveReadiness) {
            is CashShiftReadiness.AllDrawersInUse -> posText(
                Res.string.pos_w18_cash_all_drawers_title_en,
                Res.string.pos_w18_cash_all_drawers_title_ar,
            ) to posText(
                Res.string.pos_w18_cash_all_drawers_cashier_sub_en,
                Res.string.pos_w18_cash_all_drawers_cashier_sub_ar,
            )
            is CashShiftReadiness.NeedsCustodianSetup -> posText(
                Res.string.pos_w18_cash_needs_activation_title_en,
                Res.string.pos_w18_cash_needs_activation_title_ar,
            ) to posText(
                Res.string.pos_w18_cash_needs_activation_sub_en,
                Res.string.pos_w18_cash_needs_activation_sub_ar,
            )
            is CashShiftReadiness.NeedsDrawerSetup -> posText(
                Res.string.pos_w18_cash_needs_drawer_title_en,
                Res.string.pos_w18_cash_needs_drawer_title_ar,
            ) to posText(
                Res.string.pos_w18_cash_needs_drawer_sub_en,
                Res.string.pos_w18_cash_needs_drawer_sub_ar,
            )
            else -> posText(
                Res.string.pos_w16_drawer_unavailable_title_en,
                Res.string.pos_w16_drawer_unavailable_title_ar,
            ) to posText(
                Res.string.pos_w16_drawer_unavailable_body_en,
                Res.string.pos_w16_drawer_unavailable_body_ar,
            )
        }
        PosEmptyState(
            glyph = Glyph.WALLET,
            title = title,
            subtitle = body,
            actionLabel = posText(
                Res.string.pos_w18_cash_refresh_cta_en,
                Res.string.pos_w18_cash_refresh_cta_ar,
            ),
            onAction = if (enabled && !busy) refreshWaitingState else null,
            modifier = Modifier.testTag("cash-quick-open-shift-card"),
        )
        return
    }

    PosCard(
        padding = PaddingValues(22.dp),
        modifier = Modifier.testTag("cash-quick-open-shift-card"),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = tokens.brand.container,
                shape = CircleShape,
                border = BorderStroke(1.dp, tokens.brand.containerBorder),
            ) {
                PosIcon(
                    glyph = Glyph.WALLET,
                    tint = tokens.brand.action,
                    modifier = Modifier.padding(12.dp).size(24.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = if (effectiveReadiness is CashShiftReadiness.AllDrawersInUse) {
                        posText(
                            Res.string.pos_w18_cash_all_drawers_title_en,
                            Res.string.pos_w18_cash_all_drawers_title_ar,
                        )
                    } else {
                        posText(
                            Res.string.pos_w16_drawer_ready_title_en,
                            Res.string.pos_w16_drawer_ready_title_ar,
                        )
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = tokens.text.primary,
                )
                Text(
                    text = when (effectiveReadiness) {
                        is CashShiftReadiness.ReadyToOpen -> posText(
                            Res.string.pos_w16_drawer_ready_subtitle_en,
                            Res.string.pos_w16_drawer_ready_subtitle_ar,
                        )
                        is CashShiftReadiness.AllDrawersInUse -> posText(
                            Res.string.pos_w18_cash_all_drawers_manager_sub_en,
                            Res.string.pos_w18_cash_all_drawers_manager_sub_ar,
                            localizeDrawerName(effectiveReadiness.suggestedDrawerLabel, language),
                        )
                        else -> posText(
                            Res.string.pos_w15_cash_quick_setup_sub_en,
                            Res.string.pos_w15_cash_quick_setup_sub_ar,
                        )
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.text.secondary,
                )
            }
        }

        if (effectiveReadiness is CashShiftReadiness.ReadyToOpen) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = posText(
                        Res.string.pos_w16_drawer_choose_drawer_en,
                        Res.string.pos_w16_drawer_choose_drawer_ar,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.text.secondary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val activeId = selectedDrawerId ?: effectiveReadiness.defaultDrawer.reference.id
                    effectiveReadiness.drawers.forEach { choice ->
                        val cleanLabel = sanitizeDrawerDisplayLabel(
                            raw = language.text(choice.label),
                            fallback = defaultDrawerName,
                        )
                        PosChip(
                            selected = choice.reference.id == activeId,
                            enabled = enabled && !busy,
                            onClick = { selectedDrawerId = choice.reference.id },
                            label = cleanLabel,
                            leadingGlyph = Glyph.WALLET,
                        )
                    }
                }
            }
        }

        OutlinedTextField(
            value = openingFloatInput,
            onValueChange = {
                openingFloatInput = sanitizeOpeningFloatInput(it)
                errorMessage = null
            },
            singleLine = true,
            enabled = enabled && !busy,
            shape = RoundedCornerShape(12.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            label = {
                Text(
                    posText(
                        Res.string.pos_w16_drawer_opening_cash_en,
                        Res.string.pos_w16_drawer_opening_cash_ar,
                        language.currencyLabel(effectiveCurrency),
                    ),
                )
            },
            modifier = Modifier.fillMaxWidth().testTag("cash-quick-open-float-input"),
        )

        errorMessage?.let { err ->
            Notice(
                language.text(err),
                caution = true,
                code = "POS-CSH-010",
                screen = "cash.quick.open.card",
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        when {
            effectiveReadiness is CashShiftReadiness.ReadyToOpen -> {
                PosPrimaryButton(
                    text = posText(
                        Res.string.pos_w16_drawer_open_shift_cta_en,
                        Res.string.pos_w16_drawer_open_shift_cta_ar,
                    ),
                    glyph = Glyph.WALLET,
                    enabled = enabled && !busy,
                    modifier = Modifier.fillMaxWidth().testTag("cash-quick-open-shift-cta"),
                    onClick = {
                        if (busy) return@PosPrimaryButton
                        val session = runtime.localSessionFor(token) ?: return@PosPrimaryButton
                        val minor = parseMoneyMinor(openingFloatInput, effectiveCurrency)
                        if (minor == null || minor < 0L) {
                            errorMessage = posLocalText(
                                Res.string.pos_w15_reg_invalid_opening_float_en,
                                Res.string.pos_w15_reg_invalid_opening_float_ar,
                            )
                            return@PosPrimaryButton
                        }
                        val chosenDrawer = effectiveReadiness.drawers.firstOrNull { it.reference.id == selectedDrawerId }
                            ?: effectiveReadiness.defaultDrawer
                        val cleanLabel = sanitizeDrawerDisplayLabel(
                            raw = localizeDrawerName(language.text(chosenDrawer.label), language),
                            fallback = defaultDrawerName,
                        )
                        busy = true
                        errorMessage = null
                        scope.launch {
                            try {
                                when (
                                    val result = executeQuickOpenCashShift(
                                        workflows = session.workflows,
                                        openForm = effectiveReadiness.openForm,
                                        drawer = chosenDrawer,
                                        openingFloatMinor = minor,
                                        currency = effectiveCurrency,
                                    )
                                ) {
                                    is QuickOpenCashShiftResult.Opened -> {
                                        onDrawerLabelOpened(cleanLabel)
                                        runtime.notifyPendingChanged()
                                        onCompleted(
                                            posLocalText(
                                                Res.string.pos_w15_cash_quick_opened_success_en,
                                                Res.string.pos_w15_cash_quick_opened_success_ar,
                                            ),
                                        )
                                    }
                                    is QuickOpenCashShiftResult.Rejected -> {
                                        errorMessage = result.message
                                        runtime.notifyPendingChanged()
                                    }
                                    is QuickOpenCashShiftResult.NeedsRecovery -> {
                                        if (result.problem == LocalServiceProblem.SESSION_ENDED) {
                                            runtime.localSessionEnded(session)
                                        }
                                        onPendingRecovery()
                                    }
                                    is QuickOpenCashShiftResult.Unavailable -> {
                                        if (result.problem == LocalServiceProblem.SESSION_ENDED) {
                                            runtime.localSessionEnded(session)
                                        }
                                        errorMessage = localizedProblemText(result.problem)
                                    }
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } finally {
                                busy = false
                            }
                        }
                    },
                )
            }
            effectiveReadiness is CashShiftReadiness.AllDrawersInUse && canConfigure -> {
                PosPrimaryButton(
                    text = posText(
                        Res.string.pos_w18_cash_all_drawers_manager_cta_en,
                        Res.string.pos_w18_cash_all_drawers_manager_cta_ar,
                    ),
                    glyph = Glyph.WALLET,
                    enabled = enabled && !busy,
                    modifier = Modifier.fillMaxWidth().testTag("cash-quick-add-drawer-and-open-cta"),
                    onClick = {
                        if (busy) return@PosPrimaryButton
                        val session = runtime.localSessionFor(token) ?: return@PosPrimaryButton
                        val minor = parseMoneyMinor(openingFloatInput, effectiveCurrency)
                        if (minor == null || minor < 0L) {
                            errorMessage = posLocalText(
                                Res.string.pos_w15_reg_invalid_opening_float_en,
                                Res.string.pos_w15_reg_invalid_opening_float_ar,
                            )
                            return@PosPrimaryButton
                        }
                        val targetLabel = localizeDrawerName(effectiveReadiness.suggestedDrawerLabel, language)
                        busy = true
                        errorMessage = null
                        scope.launch {
                            try {
                                val setup = ensureCashCustodianConfiguredUi(
                                    workflows = session.workflows,
                                    actorId = session.display.actorId,
                                    ensureDefaultDrawer = true,
                                    defaultDrawerLabel = targetLabel,
                                    forceCreateDrawer = true,
                                    language = language,
                                )
                                if (!setup.custodianReady || !setup.drawerReady) {
                                    errorMessage = posLocalText(
                                        Res.string.pos_w18_cash_add_drawer_failed_en,
                                        Res.string.pos_w18_cash_add_drawer_failed_ar,
                                    )
                                    onPendingRecovery()
                                    return@launch
                                }
                                when (
                                    val probed = probeCashShiftReadiness(
                                        workflows = session.workflows,
                                        fallbackCurrency = effectiveCurrency,
                                        actorId = session.display.actorId,
                                        language = language,
                                    )
                                ) {
                                    is CashShiftReadiness.ReadyToOpen -> {
                                        val probedMinor = parseMoneyMinor(openingFloatInput, probed.currency)
                                        if (probedMinor == null || probedMinor < 0L) {
                                            errorMessage = posLocalText(
                                                Res.string.pos_w15_reg_invalid_opening_float_en,
                                                Res.string.pos_w15_reg_invalid_opening_float_ar,
                                            )
                                            return@launch
                                        }
                                        val newDrawer = probed.drawers.firstOrNull { choice ->
                                            choice.label.english.contains(targetLabel, ignoreCase = true) ||
                                                language.text(choice.label).contains(targetLabel, ignoreCase = true)
                                        } ?: probed.defaultDrawer
                                        val cleanLabel = sanitizeDrawerDisplayLabel(
                                            raw = localizeDrawerName(language.text(newDrawer.label), language),
                                            fallback = targetLabel,
                                        )
                                        when (
                                            val opened = executeQuickOpenCashShift(
                                                workflows = session.workflows,
                                                openForm = probed.openForm,
                                                drawer = newDrawer,
                                                openingFloatMinor = probedMinor,
                                                currency = probed.currency,
                                            )
                                        ) {
                                            is QuickOpenCashShiftResult.Opened -> {
                                                onDrawerLabelOpened(cleanLabel)
                                                runtime.notifyPendingChanged()
                                                onCompleted(
                                                    posLocalText(
                                                        Res.string.pos_w15_cash_quick_opened_success_en,
                                                        Res.string.pos_w15_cash_quick_opened_success_ar,
                                                    ),
                                                )
                                            }
                                            is QuickOpenCashShiftResult.Rejected -> {
                                                errorMessage = opened.message
                                                runtime.notifyPendingChanged()
                                            }
                                            is QuickOpenCashShiftResult.NeedsRecovery -> {
                                                if (opened.problem == LocalServiceProblem.SESSION_ENDED) {
                                                    runtime.localSessionEnded(session)
                                                }
                                                onPendingRecovery()
                                            }
                                            is QuickOpenCashShiftResult.Unavailable -> {
                                                if (opened.problem == LocalServiceProblem.SESSION_ENDED) {
                                                    runtime.localSessionEnded(session)
                                                }
                                                errorMessage = localizedProblemText(opened.problem)
                                            }
                                        }
                                    }
                                    is CashShiftReadiness.OpenSession -> {
                                        runtime.notifyPendingChanged()
                                        onCompleted(
                                            posLocalText(
                                                Res.string.pos_w15_cash_quick_opened_success_en,
                                                Res.string.pos_w15_cash_quick_opened_success_ar,
                                            ),
                                        )
                                    }
                                    else -> {
                                        localReadinessOverride = probed
                                        errorMessage = posLocalText(
                                            Res.string.pos_w18_cash_add_drawer_failed_en,
                                            Res.string.pos_w18_cash_add_drawer_failed_ar,
                                        )
                                    }
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } finally {
                                busy = false
                            }
                        }
                    },
                )
            }
            canConfigure -> {
                PosPrimaryButton(
                    text = posText(
                        Res.string.pos_w16_drawer_setup_main_and_open_en,
                        Res.string.pos_w16_drawer_setup_main_and_open_ar,
                    ),
                    glyph = Glyph.WALLET,
                    enabled = enabled && !busy,
                    modifier = Modifier.fillMaxWidth().testTag("cash-quick-setup-and-open-cta"),
                    onClick = {
                        if (busy) return@PosPrimaryButton
                        val session = runtime.localSessionFor(token) ?: return@PosPrimaryButton
                        val minor = parseMoneyMinor(openingFloatInput, effectiveCurrency)
                        if (minor == null || minor < 0L) {
                            errorMessage = posLocalText(
                                Res.string.pos_w15_reg_invalid_opening_float_en,
                                Res.string.pos_w15_reg_invalid_opening_float_ar,
                            )
                            return@PosPrimaryButton
                        }
                        busy = true
                        errorMessage = null
                        scope.launch {
                            try {
                                val setup = ensureCashCustodianConfiguredUi(
                                    workflows = session.workflows,
                                    actorId = session.display.actorId,
                                    ensureDefaultDrawer = true,
                                    defaultDrawerLabel = defaultDrawerName,
                                    language = language,
                                )
                                if (!setup.custodianReady || !setup.drawerReady) {
                                    errorMessage = posLocalText(
                                        Res.string.pos_w15_reg_cash_setup_failed_en,
                                        Res.string.pos_w15_reg_cash_setup_failed_ar,
                                    )
                                    onPendingRecovery()
                                    return@launch
                                }
                                when (
                                    val probed = probeCashShiftReadiness(
                                        workflows = session.workflows,
                                        fallbackCurrency = effectiveCurrency,
                                        actorId = session.display.actorId,
                                        language = language,
                                    )
                                ) {
                                    is CashShiftReadiness.ReadyToOpen -> {
                                        val probedMinor = parseMoneyMinor(openingFloatInput, probed.currency)
                                        if (probedMinor == null || probedMinor < 0L) {
                                            errorMessage = posLocalText(
                                                Res.string.pos_w15_reg_invalid_opening_float_en,
                                                Res.string.pos_w15_reg_invalid_opening_float_ar,
                                            )
                                            return@launch
                                        }
                                        val cleanLabel = sanitizeDrawerDisplayLabel(
                                            raw = localizeDrawerName(language.text(probed.defaultDrawer.label), language),
                                            fallback = defaultDrawerName,
                                        )
                                        when (
                                            val opened = executeQuickOpenCashShift(
                                                workflows = session.workflows,
                                                openForm = probed.openForm,
                                                drawer = probed.defaultDrawer,
                                                openingFloatMinor = probedMinor,
                                                currency = probed.currency,
                                            )
                                        ) {
                                            is QuickOpenCashShiftResult.Opened -> {
                                                onDrawerLabelOpened(cleanLabel)
                                                runtime.notifyPendingChanged()
                                                onCompleted(
                                                    posLocalText(
                                                        Res.string.pos_w15_cash_quick_opened_success_en,
                                                        Res.string.pos_w15_cash_quick_opened_success_ar,
                                                    ),
                                                )
                                            }
                                            is QuickOpenCashShiftResult.Rejected -> {
                                                errorMessage = opened.message
                                                runtime.notifyPendingChanged()
                                            }
                                            is QuickOpenCashShiftResult.NeedsRecovery -> {
                                                if (opened.problem == LocalServiceProblem.SESSION_ENDED) {
                                                    runtime.localSessionEnded(session)
                                                }
                                                onPendingRecovery()
                                            }
                                            is QuickOpenCashShiftResult.Unavailable -> {
                                                if (opened.problem == LocalServiceProblem.SESSION_ENDED) {
                                                    runtime.localSessionEnded(session)
                                                }
                                                errorMessage = localizedProblemText(opened.problem)
                                            }
                                        }
                                    }
                                    is CashShiftReadiness.OpenSession -> {
                                        runtime.notifyPendingChanged()
                                        onCompleted(
                                            posLocalText(
                                                Res.string.pos_w15_cash_quick_opened_success_en,
                                                Res.string.pos_w15_cash_quick_opened_success_ar,
                                            ),
                                        )
                                    }
                                    else -> {
                                        runtime.notifyPendingChanged()
                                        onCompleted(
                                            posLocalText(
                                                Res.string.pos_w15_cash_quick_setup_success_en,
                                                Res.string.pos_w15_cash_quick_setup_success_ar,
                                            ),
                                        )
                                    }
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } finally {
                                busy = false
                            }
                        }
                    },
                )
            }
        }
    }
}
