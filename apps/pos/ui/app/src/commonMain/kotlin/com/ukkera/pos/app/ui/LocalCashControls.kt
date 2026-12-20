package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalCashSection
import com.ukkera.pos.app.LocalCashUiQuery
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.peripherals.LocalPeripheralHardwareGateway
import com.ukkera.pos.app.peripherals.LocalReceiptDispatchStatus
import com.ukkera.pos.app.peripherals.LocalSaleReceiptPrinter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Read controls stay under the entry controller's actor, pending-result and leave guards. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalCashControls(
    query: LocalCashUiQuery,
    enabled: Boolean,
    select: (LocalCashUiQuery) -> Unit,
    destinations: () -> Unit,
    peripherals: LocalPeripheralHardwareGateway? = null,
    canKickDrawer: Boolean = false,
    verifySessionCurrent: () -> Boolean = { true },
    compact: Boolean = false,
) {
    val language = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    var kicking by remember { mutableStateOf(false) }
    var drawerFeedback by remember { mutableStateOf<LocalReceiptDispatchStatus?>(null) }

    val idLookupSections = setOf(
        LocalCashSection.OWN_SESSION,
        LocalCashSection.TRANSFER,
        LocalCashSection.SAFE_BALANCE,
    )
    var showIdLookups by remember(query.section) { mutableStateOf(query.section in idLookupSections) }
    var showCompactControls by remember(query.section) { mutableStateOf(false) }

    val showCountsToggle = query.section in setOf(
        LocalCashSection.MY_CASH,
        LocalCashSection.OWN_SESSION,
        LocalCashSection.CLOSED_REVIEW,
    )
    val showSessionActions = !query.showCounts && query.section in setOf(
        LocalCashSection.MY_CASH,
        LocalCashSection.OWN_SESSION,
    )
    val activeSectionLabel = when (query.section) {
        LocalCashSection.MY_CASH -> LocalText("My cash", "عهدتي النقدية")
        LocalCashSection.CLOSED_REVIEW -> LocalText("Closed review", "مراجعة الإغلاق")
        LocalCashSection.OWN_SESSION -> LocalText("My session by ID", "جلستي بالمعرف")
        LocalCashSection.TRANSFER -> LocalText("Transfer by ID", "التحويل بالمعرف")
        LocalCashSection.SAFE_BALANCE -> LocalText("My safe by ID", "خزنتي بالمعرف")
    }
    val drawerKickButton: @Composable (LocalPeripheralHardwareGateway) -> Unit = { gateway ->
        OutlinedButton(
            onClick = {
                if (!kicking) {
                    if (!verifySessionCurrent()) {
                        drawerFeedback = LocalReceiptDispatchStatus.HardwareFault(
                            LocalText(
                                "Active cash session could not be verified — sign in again before opening the drawer.",
                                "تعذر التحقق من الجلسة النشطة — سجّل الدخول مجددًا قبل فتح الدرج.",
                            ),
                        )
                    } else {
                        kicking = true
                        scope.launch {
                            val status = withContext(Dispatchers.Default) {
                                LocalSaleReceiptPrinter.dispatchDrawerKick(
                                    gateway = gateway,
                                    purpose = "Operator cash-drawer open (Cash workspace)",
                                )
                            }
                            drawerFeedback = status
                            kicking = false
                        }
                    }
                }
            },
            enabled = enabled && !kicking,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, InputOutline),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
            modifier = Modifier.touchTarget(),
        ) {
            PosIcon(Glyph.WALLET, tint = Muted, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(language.text(LocalText("Open cash drawer (No Sale)", "فتح درج النقدية (دون بيع)")))
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)) {
        if (compact) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                PosChip(
                    selected = true,
                    enabled = enabled,
                    onClick = { showCompactControls = !showCompactControls },
                    label = language.text(activeSectionLabel),
                )
                PosChip(
                    selected = showCompactControls,
                    enabled = enabled,
                    onClick = { showCompactControls = !showCompactControls },
                    label = language.text(LocalText("More filters & sections", "الأقسام والفلاتر")),
                    leadingGlyph = if (showCompactControls) Glyph.CHEVRON_DOWN else Glyph.CHEVRON_RIGHT,
                )
            }
            if (showSessionActions && peripherals != null && canKickDrawer) {
                drawerKickButton(peripherals)
            }
            if (showCompactControls) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    PosChip(
                        selected = query.section == LocalCashSection.MY_CASH,
                        enabled = enabled,
                        onClick = { select(query.copy(section = LocalCashSection.MY_CASH, showCounts = false)) },
                        label = language.text(LocalText("My cash", "عهدتي النقدية")),
                    )
                    PosChip(
                        selected = query.section == LocalCashSection.CLOSED_REVIEW,
                        enabled = enabled,
                        onClick = { select(query.copy(section = LocalCashSection.CLOSED_REVIEW, showCounts = false)) },
                        label = language.text(LocalText("Closed review", "مراجعة الإغلاق")),
                    )
                    if (showCountsToggle) {
                        PosChip(
                            selected = query.showCounts,
                            enabled = enabled,
                            onClick = { select(query.copy(showCounts = !query.showCounts)) },
                            label = language.text(LocalText("Count history", "سجل العد")),
                        )
                    }
                    if (showSessionActions) {
                        PosChip(
                            selected = query.closeToSafe,
                            enabled = enabled,
                            onClick = { select(query.copy(closeToSafe = !query.closeToSafe)) },
                            label = language.text(LocalText("Close to safe", "تسليم للخزنة")),
                        )
                        OutlinedButton(
                            onClick = destinations,
                            enabled = enabled,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.touchTarget(),
                        ) {
                            Text(language.text(LocalText("Safe destinations", "وجهات الخزنة")))
                        }
                    }
                    PosChip(
                        selected = showIdLookups || query.section in idLookupSections,
                        enabled = enabled,
                        onClick = { showIdLookups = !showIdLookups },
                        label = language.text(LocalText("Lookup by ID", "بحث بالمعرّف")),
                        leadingGlyph = Glyph.SEARCH,
                    )
                }
            }
        } else {
            // Compact wrapped bar: everyday shift views, actions, secondary No-Sale drawer trigger, and ID-lookup toggle.
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PosChip(
                    selected = query.section == LocalCashSection.MY_CASH,
                    enabled = enabled,
                    onClick = { select(query.copy(section = LocalCashSection.MY_CASH, showCounts = false)) },
                    label = language.text(LocalText("My cash", "عهدتي النقدية")),
                )
                PosChip(
                    selected = query.section == LocalCashSection.CLOSED_REVIEW,
                    enabled = enabled,
                    onClick = { select(query.copy(section = LocalCashSection.CLOSED_REVIEW, showCounts = false)) },
                    label = language.text(LocalText("Closed review", "مراجعة الإغلاق")),
                )
                if (showCountsToggle) {
                    PosChip(
                        selected = query.showCounts,
                        enabled = enabled,
                        onClick = { select(query.copy(showCounts = !query.showCounts)) },
                        label = language.text(LocalText("Count history", "سجل العد")),
                    )
                }
                if (showSessionActions) {
                    PosChip(
                        selected = query.closeToSafe,
                        enabled = enabled,
                        onClick = { select(query.copy(closeToSafe = !query.closeToSafe)) },
                        label = language.text(LocalText("Close to safe", "تسليم للخزنة")),
                    )
                    OutlinedButton(
                        onClick = destinations,
                        enabled = enabled,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.touchTarget(),
                    ) {
                        Text(language.text(LocalText("Safe destinations", "وجهات الخزنة")))
                    }
                    if (peripherals != null && canKickDrawer) {
                        drawerKickButton(peripherals)
                    }
                }
                PosChip(
                    selected = showIdLookups || query.section in idLookupSections,
                    enabled = enabled,
                    onClick = { showIdLookups = !showIdLookups },
                    label = language.text(LocalText("Lookup by ID", "بحث بالمعرّف")),
                    leadingGlyph = Glyph.SEARCH,
                )
            }
        }

        if (showIdLookups && (!compact || showCompactControls)) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
            ) {
                listOf(
                    LocalCashSection.OWN_SESSION to LocalText("My session by ID", "جلستي بالمعرف"),
                    LocalCashSection.TRANSFER to LocalText("Transfer by ID", "التحويل بالمعرف"),
                    LocalCashSection.SAFE_BALANCE to LocalText("My safe by ID", "خزنتي بالمعرف"),
                ).forEach { (section, label) ->
                    PosChip(
                        selected = query.section == section,
                        enabled = enabled,
                        onClick = { select(query.copy(section = section, showCounts = false)) },
                        label = language.text(label),
                    )
                }
            }
        }

        drawerFeedback?.let { fb ->
            Notice(language.text(fb.message), caution = fb.caution)
        }

        val helperCaption = when {
            query.showCounts -> LocalText(
                "Read-only original counts and reasoned recounts, newest first.",
                "عرض فقط للعد الأصلي وإعادات العد بأسبابها، الأحدث أولًا.",
            )
            query.section == LocalCashSection.OWN_SESSION -> LocalText(
                "Enter a cash session ID in the search bar to inspect an open or submitted shift.",
                "أدخل معرف الجلسة النقدية في شريط البحث لعرض وردية مفتوحة أو مغلقة.",
            )
            query.section == LocalCashSection.CLOSED_REVIEW -> LocalText(
                "Enter a submitted session ID to review (requires review permission; no self-review).",
                "أدخل معرف جلسة مغلقة للمراجعة (يتطلب صلاحية مراجعة دون مراجعة ذاتية).",
            )
            query.section == LocalCashSection.TRANSFER -> LocalText(
                "Enter a transfer ID to inspect (sender or receiving custodian only).",
                "أدخل معرف التحويل للفحص (للمرسل أو أمين عهدة الاستلام فقط).",
            )
            query.section == LocalCashSection.SAFE_BALANCE -> LocalText(
                "Enter a safe ID to inspect your own custody balance.",
                "أدخل معرف الخزنة لفحص رصيد عهدتك.",
            )
            else -> null
        }
        helperCaption?.let {
            Text(text = language.text(it), style = MaterialTheme.typography.bodySmall, color = Muted)
        }
    }
}
