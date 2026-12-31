package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.CashShiftReadiness
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.QuickOpenCashShiftResult
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.ensureCashCustodianConfiguredUi
import com.ukkera.pos.app.executeQuickOpenCashShift
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.probeCashShiftReadiness
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.sanitizeOpeningFloatInput
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * 1-click Quick Open Shift card displayed at the top of the Cash Drawer workflow (`LocalWorkflow.CASH`)
 * whenever the signed-in operator does not currently have an open shift. Preserves all advanced forms
 * underneath for managers and tests while removing raw ISO-date/UUID/timestamp friction for cashiers.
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
) {
    if (readiness is CashShiftReadiness.OpenSession || readiness is CashShiftReadiness.Unavailable) return

    val language = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    val effectiveCurrency = (readiness as? CashShiftReadiness.ReadyToOpen)?.currency ?: branchCurrency
    val defaultFloat = remember(effectiveCurrency) { formatMoneyCanonical(0L, effectiveCurrency) }

    var openingFloatInput by remember(effectiveCurrency) { mutableStateOf(defaultFloat) }
    var selectedDrawerId by remember(readiness) {
        mutableStateOf((readiness as? CashShiftReadiness.ReadyToOpen)?.defaultDrawer?.reference?.id)
    }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<LocalText?>(null) }

    val canConfigure = when (readiness) {
        is CashShiftReadiness.NeedsDrawerSetup -> readiness.canConfigure
        is CashShiftReadiness.NeedsCustodianSetup -> readiness.canConfigure
        else -> false
    }

    PosCard(
        padding = PaddingValues(18.dp),
        modifier = Modifier.testTag("cash-quick-open-shift-card"),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(color = Mint, shape = CircleShape) {
                PosIcon(Glyph.WALLET, tint = PrimaryEmerald, modifier = Modifier.padding(10.dp).size(22.dp))
            }
            CardHeading(
                title = posText(Res.string.pos_w15_cash_quick_open_title_en, Res.string.pos_w15_cash_quick_open_title_ar),
                subtitle = when (readiness) {
                    is CashShiftReadiness.ReadyToOpen -> posText(
                        Res.string.pos_w15_cash_quick_open_sub_en,
                        Res.string.pos_w15_cash_quick_open_sub_ar,
                    )
                    is CashShiftReadiness.NeedsDrawerSetup,
                    is CashShiftReadiness.NeedsCustodianSetup,
                    -> if (canConfigure) {
                        posText(
                            Res.string.pos_w15_cash_quick_setup_sub_en,
                            Res.string.pos_w15_cash_quick_setup_sub_ar,
                        )
                    } else if (readiness is CashShiftReadiness.NeedsDrawerSetup) {
                        posText(
                            Res.string.pos_w15_reg_needs_manager_drawer_setup_en,
                            Res.string.pos_w15_reg_needs_manager_drawer_setup_ar,
                        )
                    } else {
                        posText(
                            Res.string.pos_w15_reg_needs_manager_cash_setup_en,
                            Res.string.pos_w15_reg_needs_manager_cash_setup_ar,
                        )
                    }
                    else -> null
                },
                modifier = Modifier.weight(1f),
            )
        }

        if (readiness is CashShiftReadiness.ReadyToOpen) {
            if (readiness.drawers.size > 1) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    readiness.drawers.forEach { choice ->
                        PosChip(
                            selected = choice.reference.id == (selectedDrawerId ?: readiness.defaultDrawer.reference.id),
                            enabled = enabled && !busy,
                            onClick = { selectedDrawerId = choice.reference.id },
                            label = language.text(choice.label),
                        )
                    }
                }
            } else {
                Text(
                    "${posText(Res.string.pos_w15_reg_drawer_label_en, Res.string.pos_w15_reg_drawer_label_ar)}: ${language.text(readiness.defaultDrawer.label)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                )
            }
        }

        if (readiness is CashShiftReadiness.ReadyToOpen || canConfigure) {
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
                            Res.string.pos_w15_reg_opening_float_label_en,
                            Res.string.pos_w15_reg_opening_float_label_ar,
                            language.currencyLabel(effectiveCurrency),
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth().testTag("cash-quick-open-float-input"),
            )
        }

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
            readiness is CashShiftReadiness.ReadyToOpen -> {
                PosPrimaryButton(
                    text = posText(Res.string.pos_w15_cash_quick_open_cta_en, Res.string.pos_w15_cash_quick_open_cta_ar),
                    glyph = Glyph.WALLET,
                    enabled = enabled && !busy,
                    modifier = Modifier.testTag("cash-quick-open-shift-cta"),
                    onClick = {
                        val session = runtime.localSessionFor(token) ?: return@PosPrimaryButton
                        val minor = parseMoneyMinor(openingFloatInput, effectiveCurrency)
                        if (minor == null || minor < 0L) {
                            errorMessage = posLocalText(
                                Res.string.pos_w15_reg_invalid_opening_float_en,
                                Res.string.pos_w15_reg_invalid_opening_float_ar,
                            )
                            return@PosPrimaryButton
                        }
                        val chosenDrawer = readiness.drawers.firstOrNull { it.reference.id == selectedDrawerId }
                            ?: readiness.defaultDrawer
                        busy = true
                        errorMessage = null
                        scope.launch {
                            try {
                                when (
                                    val result = executeQuickOpenCashShift(
                                        workflows = session.workflows,
                                        openForm = readiness.openForm,
                                        drawer = chosenDrawer,
                                        openingFloatMinor = minor,
                                        currency = effectiveCurrency,
                                    )
                                ) {
                                    is QuickOpenCashShiftResult.Opened -> {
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
            canConfigure -> {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PosPrimaryButton(
                        text = posText(
                            Res.string.pos_w15_cash_quick_setup_and_open_cta_en,
                            Res.string.pos_w15_cash_quick_setup_and_open_cta_ar,
                        ),
                        glyph = Glyph.WALLET,
                        enabled = enabled && !busy,
                        modifier = Modifier.testTag("cash-quick-setup-and-open-cta"),
                        onClick = {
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
                                    )
                                    if (!setup.custodianReady) {
                                        errorMessage = posLocalText(
                                            Res.string.pos_w15_reg_cash_setup_failed_en,
                                            Res.string.pos_w15_reg_cash_setup_failed_ar,
                                        )
                                        onPendingRecovery()
                                        return@launch
                                    }
                                    when (val probed = probeCashShiftReadiness(session.workflows, effectiveCurrency)) {
                                        is CashShiftReadiness.ReadyToOpen -> {
                                            val probedMinor = parseMoneyMinor(openingFloatInput, probed.currency)
                                            if (probedMinor == null || probedMinor < 0L) {
                                                errorMessage = posLocalText(
                                                    Res.string.pos_w15_reg_invalid_opening_float_en,
                                                    Res.string.pos_w15_reg_invalid_opening_float_ar,
                                                )
                                                return@launch
                                            }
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
                    PosSecondaryButton(
                        text = posText(
                            Res.string.pos_w15_cash_quick_setup_cta_en,
                            Res.string.pos_w15_cash_quick_setup_cta_ar,
                        ),
                        enabled = enabled && !busy,
                        modifier = Modifier.testTag("cash-quick-setup-only-cta"),
                        onClick = {
                            val session = runtime.localSessionFor(token) ?: return@PosSecondaryButton
                            busy = true
                            errorMessage = null
                            scope.launch {
                                try {
                                    val setup = ensureCashCustodianConfiguredUi(
                                        workflows = session.workflows,
                                        actorId = session.display.actorId,
                                        ensureDefaultDrawer = true,
                                    )
                                    runtime.notifyPendingChanged()
                                    if (setup.custodianReady) {
                                        onCompleted(
                                            posLocalText(
                                                Res.string.pos_w15_cash_quick_setup_success_en,
                                                Res.string.pos_w15_cash_quick_setup_success_ar,
                                            ),
                                        )
                                    } else {
                                        errorMessage = posLocalText(
                                            Res.string.pos_w15_reg_cash_setup_failed_en,
                                            Res.string.pos_w15_reg_cash_setup_failed_ar,
                                        )
                                        onPendingRecovery()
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
}
