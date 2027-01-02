package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.EntryPresentation
import com.ukkera.pos.app.PlatformCapabilities
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.training.SimulatedMasterAndPairingPanel
import com.ukkera.pos.app.training.TrainingAnchorIds
import com.ukkera.pos.app.training.TrainingCategory
import com.ukkera.pos.app.training.TrainingKitchenStage
import com.ukkera.pos.app.training.TrainingOperatingMode
import com.ukkera.pos.app.training.TrainingOrderChannel
import com.ukkera.pos.app.training.TrainingOrderStatus
import com.ukkera.pos.app.training.TrainingReportRange
import com.ukkera.pos.app.training.TrainingSandboxTestTags
import com.ukkera.pos.app.training.TrainingStaffRole
import com.ukkera.pos.app.training.TrainingWorkspace
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money

@Composable
private fun Page(content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val pagePadding = if (maxWidth < 600.dp) 12.dp else 24.dp
        Column(
            Modifier
                .widthIn(max = 1040.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(pagePadding),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
    }
}

@Composable
internal fun LiveUnavailableScreen(area: AppArea) {
    Page {
        SectionHeading(areaTitle(area))
        PosCard {
            StatusPill(
                posText(Res.string.pos_ops_area_unavailable_en, Res.string.pos_ops_area_unavailable_ar),
                caution = true,
            )
            Notice(copy(Copy.LIVE_FEATURE_NOTICE))
            Text(
                posText(Res.string.pos_ops_live_area_unavailable_help_en, Res.string.pos_ops_live_area_unavailable_help_ar),
                style = MaterialTheme.typography.bodyMedium,
                color = Muted,
            )
        }
    }
}

@Composable
private fun kitchenStageLabel(stage: TrainingKitchenStage): String = when (stage) {
    TrainingKitchenStage.WAITING -> posText(Res.string.pos_w19_trns_kitchen_waiting_en, Res.string.pos_w19_trns_kitchen_waiting_ar)
    TrainingKitchenStage.PREPARING -> posText(Res.string.pos_w19_trns_kitchen_preparing_en, Res.string.pos_w19_trns_kitchen_preparing_ar)
    TrainingKitchenStage.READY -> posText(Res.string.pos_w19_trns_kitchen_ready_en, Res.string.pos_w19_trns_kitchen_ready_ar)
    TrainingKitchenStage.SERVED -> posText(Res.string.pos_w19_trns_kitchen_served_en, Res.string.pos_w19_trns_kitchen_served_ar)
}

@Composable
private fun channelLabel(channel: TrainingOrderChannel): String = copy(
    when (channel) {
        TrainingOrderChannel.COUNTER_SALE -> Copy.COUNTER_SALE
        TrainingOrderChannel.TABLE_ORDER -> Copy.TABLE_ORDER
        TrainingOrderChannel.DELIVERY_ORDER -> Copy.DELIVERY_ORDER
    },
)

@Composable
private fun staffRoleLabel(role: TrainingStaffRole): String = when (role) {
    TrainingStaffRole.MANAGER -> posText(Res.string.pos_w19_trns_staff_role_manager_en, Res.string.pos_w19_trns_staff_role_manager_ar)
    TrainingStaffRole.CASHIER -> posText(Res.string.pos_w19_trns_staff_role_cashier_en, Res.string.pos_w19_trns_staff_role_cashier_ar)
    TrainingStaffRole.KITCHEN -> posText(Res.string.pos_w19_trns_staff_role_kitchen_en, Res.string.pos_w19_trns_staff_role_kitchen_ar)
}

@Composable
internal fun OrdersScreen(open: (DomainId) -> Unit) {
    val language = LocalAppLanguage.current
    val sandbox = remember { TrainingWorkspace.currentSandbox() }
    val state by sandbox.state.collectAsState()
    val onAnchorInteracted = LocalOnTrainingAnchorInteracted.current
    var feedback by remember { mutableStateOf<String?>(null) }

    val nextKitchenOrder = state.orders.firstOrNull {
        it.status != TrainingOrderStatus.REFUNDED && it.kitchenStage != TrainingKitchenStage.SERVED
    }
    val nextRefundableOrder = state.orders.firstOrNull { it.status != TrainingOrderStatus.REFUNDED }

    Page {
        SectionHeading(copy(Copy.ORDERS_TITLE), copy(Copy.ORDERS_HELP))
        StatusPill(copy(Copy.INTERACTIVE_TRAINING), caution = true)
        feedback?.let { msg ->
            Notice(msg, info = true, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        Column(
            modifier = Modifier.fillMaxWidth().spotlightAnchor(TrainingAnchorIds.ORDERS_LIST),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.orders.forEach { order ->
                val numText = language.digits(order.number.toString().padStart(3, '0'))
                Surface(
                    onClick = { open(order.id) },
                    modifier = Modifier.fillMaxWidth().visibleKeyboardFocus(),
                    color = SurfaceWhite,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Outline),
                    shadowElevation = 1.dp,
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(18.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(color = SurfaceSubtle, shape = RoundedCornerShape(10.dp)) {
                            PosIcon(Glyph.ORDER, tint = Forest, modifier = Modifier.padding(10.dp).size(20.dp))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    copy(Copy.EXAMPLE_ORDER, numText),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                )
                                Text(
                                    language.money(order.total),
                                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    color = Forest,
                                )
                            }
                            Text(
                                channelLabel(order.channel),
                                style = MaterialTheme.typography.bodySmall,
                                color = Muted,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatusPill(
                                    text = when (order.status) {
                                        TrainingOrderStatus.REFUNDED -> posText(Res.string.pos_w19_trns_order_refunded_en, Res.string.pos_w19_trns_order_refunded_ar)
                                        TrainingOrderStatus.COMPLETED -> posText(Res.string.pos_w19_trns_order_completed_en, Res.string.pos_w19_trns_order_completed_ar)
                                        TrainingOrderStatus.ACTIVE -> kitchenStageLabel(order.kitchenStage)
                                    },
                                    caution = order.status == TrainingOrderStatus.REFUNDED || order.kitchenStage == TrainingKitchenStage.WAITING,
                                    info = order.kitchenStage == TrainingKitchenStage.PREPARING,
                                )
                            }
                        }
                        PosIcon(Glyph.CHEVRON_RIGHT, tint = Muted)
                    }
                }
            }
        }
        PosCard {
            CardHeading(posText(Res.string.pos_w17_trn_sandbox_kitchen_title_en, Res.string.pos_w17_trn_sandbox_kitchen_title_ar))
            PosSecondaryButton(
                text = posText(Res.string.pos_w17_trn_sandbox_kitchen_bump_en, Res.string.pos_w17_trn_sandbox_kitchen_bump_ar),
                onClick = {
                    val target = nextKitchenOrder
                    if (target != null) {
                        val bumped = sandbox.bumpKitchenOrder(target.id)
                        onAnchorInteracted?.invoke(TrainingAnchorIds.ORDERS_KITCHEN_BUMP)
                        if (bumped != null) {
                            val stageName = when (bumped) {
                                TrainingKitchenStage.WAITING -> posResolvedText(language, Res.string.pos_w19_trns_kitchen_waiting_en, Res.string.pos_w19_trns_kitchen_waiting_ar)
                                TrainingKitchenStage.PREPARING -> posResolvedText(language, Res.string.pos_w19_trns_kitchen_preparing_en, Res.string.pos_w19_trns_kitchen_preparing_ar)
                                TrainingKitchenStage.READY -> posResolvedText(language, Res.string.pos_w19_trns_kitchen_ready_en, Res.string.pos_w19_trns_kitchen_ready_ar)
                                TrainingKitchenStage.SERVED -> posResolvedText(language, Res.string.pos_w19_trns_kitchen_served_en, Res.string.pos_w19_trns_kitchen_served_ar)
                            }
                            feedback = posResolvedText(
                                language,
                                Res.string.pos_w19_trns_kitchen_bumped_msg_en,
                                Res.string.pos_w19_trns_kitchen_bumped_msg_ar,
                                language.digits(target.number.toString().padStart(3, '0')),
                                stageName,
                            )
                        }
                    }
                },
                enabled = nextKitchenOrder != null,
                glyph = Glyph.CHECK_CIRCLE,
                modifier = Modifier.spotlightAnchor(TrainingAnchorIds.ORDERS_KITCHEN_BUMP),
            )
        }
        PosCard {
            CardHeading(posText(Res.string.pos_w17_trn_sandbox_returns_title_en, Res.string.pos_w17_trn_sandbox_returns_title_ar))
            PosSecondaryButton(
                text = posText(Res.string.pos_w17_trn_sandbox_returns_btn_en, Res.string.pos_w17_trn_sandbox_returns_btn_ar),
                onClick = {
                    val target = nextRefundableOrder
                    if (target != null && sandbox.refundOrder(target.id)) {
                        onAnchorInteracted?.invoke(TrainingAnchorIds.ORDERS_RETURNS)
                        feedback = posResolvedText(
                            language,
                            Res.string.pos_w19_trns_refund_done_msg_en,
                            Res.string.pos_w19_trns_refund_done_msg_ar,
                            language.digits(target.number.toString().padStart(3, '0')),
                        )
                    }
                },
                enabled = nextRefundableOrder != null,
                glyph = Glyph.ORDER,
                modifier = Modifier.spotlightAnchor(TrainingAnchorIds.ORDERS_RETURNS),
            )
        }
        Notice(copy(Copy.RECOVER_BEFORE_RETRY), info = true)
    }
}

@Composable
internal fun OrderDetailScreen(id: DomainId) {
    val sandbox = remember { TrainingWorkspace.currentSandbox() }
    val state by sandbox.state.collectAsState()
    val order = state.orders.firstOrNull { it.id == id }
    if (order == null) { LiveUnavailableScreen(AppArea.ORDERS); return }
    val language = LocalAppLanguage.current
    val numText = language.digits(order.number.toString().padStart(3, '0'))
    var actionNotice by remember { mutableStateOf<String?>(null) }

    Page {
        SectionHeading(copy(Copy.EXAMPLE_ORDER, numText), channelLabel(order.channel))
        StatusPill(
            text = if (order.status == TrainingOrderStatus.REFUNDED) {
                posText(Res.string.pos_w19_trns_order_refunded_en, Res.string.pos_w19_trns_order_refunded_ar)
            } else {
                kitchenStageLabel(order.kitchenStage)
            },
            caution = order.status == TrainingOrderStatus.REFUNDED || order.kitchenStage == TrainingKitchenStage.WAITING,
        )
        actionNotice?.let { Notice(it, info = true) }
        Notice(copy(Copy.QUOTE_NOT_RECEIPT))
        PosCard {
            CardHeading(copy(Copy.ORDER_BASKET))
            order.lines.forEach { line ->
                TotalRow(
                    "${language.text(line.product.name)} × ${language.digits(line.quantity.toString())}",
                    language.money(line.total),
                )
            }
            HorizontalDivider(color = Outline)
            TotalRow(copy(Copy.TOTAL), language.money(order.total), prominent = true)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (order.status != TrainingOrderStatus.REFUNDED && order.kitchenStage != TrainingKitchenStage.SERVED) {
                PosPrimaryButton(
                    text = posText(Res.string.pos_w19_trns_bump_stage_btn_en, Res.string.pos_w19_trns_bump_stage_btn_ar),
                    onClick = {
                        val bumped = sandbox.bumpKitchenOrder(order.id)
                        if (bumped != null) {
                            val stageName = when (bumped) {
                                TrainingKitchenStage.WAITING -> posResolvedText(language, Res.string.pos_w19_trns_kitchen_waiting_en, Res.string.pos_w19_trns_kitchen_waiting_ar)
                                TrainingKitchenStage.PREPARING -> posResolvedText(language, Res.string.pos_w19_trns_kitchen_preparing_en, Res.string.pos_w19_trns_kitchen_preparing_ar)
                                TrainingKitchenStage.READY -> posResolvedText(language, Res.string.pos_w19_trns_kitchen_ready_en, Res.string.pos_w19_trns_kitchen_ready_ar)
                                TrainingKitchenStage.SERVED -> posResolvedText(language, Res.string.pos_w19_trns_kitchen_served_en, Res.string.pos_w19_trns_kitchen_served_ar)
                            }
                            actionNotice = posResolvedText(
                                language,
                                Res.string.pos_w19_trns_kitchen_bumped_msg_en,
                                Res.string.pos_w19_trns_kitchen_bumped_msg_ar,
                                numText,
                                stageName,
                            )
                        }
                    },
                    glyph = Glyph.CHECK_CIRCLE,
                    modifier = Modifier.weight(1f),
                )
            }
            if (order.status != TrainingOrderStatus.REFUNDED) {
                PosSecondaryButton(
                    text = posText(Res.string.pos_w19_trns_refund_btn_en, Res.string.pos_w19_trns_refund_btn_ar),
                    onClick = {
                        if (sandbox.refundOrder(order.id)) {
                            actionNotice = posResolvedText(
                                language,
                                Res.string.pos_w19_trns_refund_done_msg_en,
                                Res.string.pos_w19_trns_refund_done_msg_ar,
                                numText,
                            )
                        }
                    },
                    glyph = Glyph.ORDER,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Notice(copy(Copy.RECOVER_BEFORE_RETRY), info = true)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DrawerScreen(state: EntryPresentation, change: ((EntryPresentation) -> EntryPresentation) -> Unit) {
    val language = LocalAppLanguage.current
    val sandbox = remember { TrainingWorkspace.currentSandbox() }
    val sandboxState by sandbox.state.collectAsState()
    val onAnchorInteracted = LocalOnTrainingAnchorInteracted.current
    val count = parseTrainingCash(state.countedCash)
    var selectedDrawerTab by remember { mutableIntStateOf(0) }
    val currency = sandboxState.currency

    Page {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionHeading(copy(Copy.DRAWER_TITLE), copy(Copy.DRAWER_HELP), modifier = Modifier.weight(1f))
            StatusPill(
                text = if (sandboxState.drawerShiftOpen) {
                    posText(Res.string.pos_w19_trns_shift_open_pill_en, Res.string.pos_w19_trns_shift_open_pill_ar)
                } else {
                    posText(Res.string.pos_w19_trns_shift_closed_pill_en, Res.string.pos_w19_trns_shift_closed_pill_ar)
                },
                caution = !sandboxState.drawerShiftOpen,
            )
        }
        PosTabBar(
            tabs = listOf(
                PosTabItem("shift", copy(Copy.DRAWER_TITLE), glyph = Glyph.WALLET),
                PosTabItem("safes", posText(Res.string.pos_w17_trn_m08_s02_title_en, Res.string.pos_w17_trn_m08_s02_title_ar), glyph = Glyph.SHIELD),
                PosTabItem("history", posText(Res.string.pos_w17_trn_m08_s03_title_en, Res.string.pos_w17_trn_m08_s03_title_ar), glyph = Glyph.CLOCK),
            ),
            selectedIndex = selectedDrawerTab,
            onSelect = { idx ->
                selectedDrawerTab = idx
                onAnchorInteracted?.invoke(TrainingAnchorIds.DRAWER_TABS)
                if (idx == 1) onAnchorInteracted?.invoke(TrainingAnchorIds.DRAWER_SAFES_TAB)
            },
            modifier = Modifier.spotlightAnchor(TrainingAnchorIds.DRAWER_TABS),
        )

        when (selectedDrawerTab) {
            0 -> {
                BoxWithConstraints(
                    Modifier
                        .fillMaxWidth()
                        .spotlightAnchor(TrainingAnchorIds.DRAWER_HERO),
                ) {
                    val expectedMoney = Money(currency, sandboxState.expectedDrawerCashMinor)
                    if (maxWidth >= 680.dp) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            KpiMetricTile(
                                label = copy(Copy.OPENING_FLOAT),
                                value = language.money(Money(currency, sandboxState.openingFloatMinor)),
                                modifier = Modifier.weight(1f),
                            )
                            KpiMetricTile(
                                label = copy(Copy.CASH_RECEIVED),
                                value = language.money(Money(currency, sandboxState.cashReceivedMinor)),
                                modifier = Modifier.weight(1f),
                            )
                            KpiMetricTile(
                                label = copy(Copy.CASH_PAID_OUT),
                                value = language.money(Money(currency, sandboxState.cashPaidOutMinor)),
                                modifier = Modifier.weight(1f),
                            )
                            KpiMetricTile(
                                label = copy(Copy.EXPECTED_CASH),
                                value = language.money(expectedMoney),
                                accent = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                KpiMetricTile(
                                    label = copy(Copy.OPENING_FLOAT),
                                    value = language.money(Money(currency, sandboxState.openingFloatMinor)),
                                    modifier = Modifier.weight(1f),
                                )
                                KpiMetricTile(
                                    label = copy(Copy.CASH_RECEIVED),
                                    value = language.money(Money(currency, sandboxState.cashReceivedMinor)),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                KpiMetricTile(
                                    label = copy(Copy.CASH_PAID_OUT),
                                    value = language.money(Money(currency, sandboxState.cashPaidOutMinor)),
                                    modifier = Modifier.weight(1f),
                                )
                                KpiMetricTile(
                                    label = copy(Copy.EXPECTED_CASH),
                                    value = language.money(expectedMoney),
                                    accent = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
                PosCard {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PosSecondaryButton(
                            text = posText(Res.string.pos_w17_trn_sandbox_drawer_open_btn_en, Res.string.pos_w17_trn_sandbox_drawer_open_btn_ar),
                            onClick = {
                                sandbox.openShift(50_000L)
                                onAnchorInteracted?.invoke(TrainingAnchorIds.DRAWER_OPEN_SHIFT)
                            },
                            enabled = !sandboxState.drawerShiftOpen,
                            glyph = Glyph.WALLET,
                            modifier = Modifier.spotlightAnchor(TrainingAnchorIds.DRAWER_OPEN_SHIFT),
                        )
                        PosSecondaryButton(
                            text = posText(Res.string.pos_w17_trn_sandbox_drawer_pop_btn_en, Res.string.pos_w17_trn_sandbox_drawer_pop_btn_ar),
                            onClick = {
                                sandbox.popDrawer()
                                onAnchorInteracted?.invoke(TrainingAnchorIds.DRAWER_ACTION_POP)
                            },
                            enabled = sandboxState.drawerShiftOpen,
                            glyph = Glyph.PLAY,
                            modifier = Modifier.spotlightAnchor(TrainingAnchorIds.DRAWER_ACTION_POP),
                        )
                        PosSecondaryButton(
                            text = posText(Res.string.pos_w17_trn_sandbox_drawer_in_btn_en, Res.string.pos_w17_trn_sandbox_drawer_in_btn_ar),
                            onClick = {
                                sandbox.recordCashIn(10_000L)
                                onAnchorInteracted?.invoke(TrainingAnchorIds.DRAWER_ACTION_CASH_IN)
                            },
                            enabled = sandboxState.drawerShiftOpen,
                            glyph = Glyph.PLUS,
                            modifier = Modifier.spotlightAnchor(TrainingAnchorIds.DRAWER_ACTION_CASH_IN),
                        )
                        PosSecondaryButton(
                            text = posText(Res.string.pos_w17_trn_sandbox_drawer_out_btn_en, Res.string.pos_w17_trn_sandbox_drawer_out_btn_ar),
                            onClick = {
                                sandbox.recordCashOut(5_000L)
                                onAnchorInteracted?.invoke(TrainingAnchorIds.DRAWER_ACTION_CASH_OUT)
                            },
                            enabled = sandboxState.drawerShiftOpen,
                            glyph = Glyph.MINUS,
                            modifier = Modifier.spotlightAnchor(TrainingAnchorIds.DRAWER_ACTION_CASH_OUT),
                        )
                        PosSecondaryButton(
                            text = posText(Res.string.pos_w19_trns_safe_drop_btn_en, Res.string.pos_w19_trns_safe_drop_btn_ar),
                            onClick = {
                                sandbox.recordSafeDrop(20_000L)
                                onAnchorInteracted?.invoke(TrainingAnchorIds.DRAWER_SAFES_TAB)
                            },
                            enabled = sandboxState.drawerShiftOpen && sandboxState.expectedDrawerCashMinor > 0L,
                            glyph = Glyph.SHIELD,
                            modifier = Modifier.spotlightAnchor(TrainingAnchorIds.DRAWER_SAFES_TAB),
                        )
                    }
                }
                PosCard(modifier = Modifier.spotlightAnchor(TrainingAnchorIds.DRAWER_HISTORY_REVIEWS)) {
                    CardHeading(copy(Copy.COUNTED_CASH), copy(Copy.COUNT_HELP))
                    OutlinedTextField(
                        value = state.countedCash,
                        onValueChange = { input -> change { it.copy(countedCash = input.take(16)) } },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = SurfaceWhite,
                            unfocusedContainerColor = SurfaceWhite,
                            focusedBorderColor = PrimaryEmerald,
                            unfocusedBorderColor = Outline,
                        ),
                        label = { Text(copy(Copy.COUNTED_CASH)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        isError = state.countedCash.isNotBlank() && count == null,
                        supportingText = { Text(copy(Copy.COUNT_HELP)) },
                    )
                    if (count != null) {
                        val variance = count - sandboxState.expectedDrawerCashMinor
                        Surface(
                            color = if (variance == 0L) Mint else AmberSurface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, if (variance == 0L) PrimaryEmerald else AmberBorder),
                        ) {
                            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                                TotalRow(copy(Copy.VARIANCE), language.money(Money(currency, variance)), prominent = true)
                            }
                        }
                    }
                    PosPrimaryButton(
                        text = copy(Copy.SUBMIT_CLOSE),
                        onClick = {
                            val countedMinor = count ?: sandboxState.expectedDrawerCashMinor
                            sandbox.closeShift(countedMinor)
                            change { it.copy(countedCash = "") }
                            onAnchorInteracted?.invoke(TrainingAnchorIds.DRAWER_ACTION_CLOSE)
                        },
                        enabled = sandboxState.drawerShiftOpen && (state.countedCash.isBlank() || count != null),
                        glyph = Glyph.CHECK_CIRCLE,
                        modifier = Modifier
                            .fillMaxWidth()
                            .spotlightAnchor(TrainingAnchorIds.DRAWER_ACTION_CLOSE),
                    )
                }
            }
            1 -> {
                PosCard(modifier = Modifier.spotlightAnchor(TrainingAnchorIds.DRAWER_SAFES_TAB)) {
                    CardHeading(
                        posText(Res.string.pos_w19_trns_safe_balance_label_en, Res.string.pos_w19_trns_safe_balance_label_ar),
                        posText(Res.string.pos_w19_trns_safe_help_en, Res.string.pos_w19_trns_safe_help_ar),
                    )
                    KpiMetricTile(
                        label = posText(Res.string.pos_w19_trns_safe_balance_label_en, Res.string.pos_w19_trns_safe_balance_label_ar),
                        value = language.money(Money(currency, sandboxState.safeBalanceMinor)),
                        accent = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PosPrimaryButton(
                            text = posText(Res.string.pos_w19_trns_safe_drop_btn_en, Res.string.pos_w19_trns_safe_drop_btn_ar),
                            onClick = { sandbox.recordSafeDrop(20_000L) },
                            enabled = sandboxState.drawerShiftOpen && sandboxState.expectedDrawerCashMinor > 0L,
                            glyph = Glyph.SHIELD,
                        )
                        PosSecondaryButton(
                            text = posText(Res.string.pos_w19_trns_safe_withdraw_btn_en, Res.string.pos_w19_trns_safe_withdraw_btn_ar),
                            onClick = { sandbox.withdrawFromSafe(20_000L) },
                            enabled = sandboxState.safeBalanceMinor > 0L,
                            glyph = Glyph.WALLET,
                        )
                    }
                }
            }
            else -> {
                PosCard(modifier = Modifier.spotlightAnchor(TrainingAnchorIds.DRAWER_HISTORY_REVIEWS)) {
                    CardHeading(
                        posText(Res.string.pos_w19_trns_drawer_history_title_en, Res.string.pos_w19_trns_drawer_history_title_ar),
                    )
                    sandboxState.drawerEvents.forEachIndexed { idx, event ->
                        if (idx > 0) HorizontalDivider(color = Outline)
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = language.text(event.summary),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            event.amountDeltaMinor?.let { delta ->
                                Text(
                                    text = language.money(Money(event.currency, delta)),
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                    color = if (delta >= 0L) PrimaryEmerald else ErrorText,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun StockScreen(training: TrainingWorkspace, state: EntryPresentation, change: ((EntryPresentation) -> EntryPresentation) -> Unit) {
    val language = LocalAppLanguage.current
    val sandbox = training.sandbox
    val sandboxState by sandbox.state.collectAsState()
    val onAnchorInteracted = LocalOnTrainingAnchorInteracted.current
    val products = remember(training, sandboxState.products, state.query) {
        training.search(state.query, null)
    }
    val totalUnits = remember(products) { products.sumOf { it.available } }
    var feedback by remember { mutableStateOf<String?>(null) }

    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val pagePadding = if (maxWidth < 600.dp) 12.dp else 24.dp
        LazyColumn(
            Modifier.widthIn(max = 1040.dp).fillMaxSize().padding(pagePadding),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { SectionHeading(copy(Copy.STOCK_TITLE), copy(Copy.STOCK_HELP)) }
            feedback?.let { msg ->
                item { Notice(msg, info = true, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    KpiMetricTile(
                        label = posText(Res.string.pos_workflow_matching_skus_en, Res.string.pos_workflow_matching_skus_ar),
                        value = language.digits(products.size.toString()),
                        modifier = Modifier.weight(1f),
                    )
                    KpiMetricTile(
                        label = posText(Res.string.pos_workflow_units_on_hand_en, Res.string.pos_workflow_units_on_hand_ar),
                        value = language.digits(totalUnits.toString()),
                        accent = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            item {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = { input ->
                        change { it.copy(query = input.take(80)) }
                        onAnchorInteracted?.invoke(TrainingAnchorIds.STOCK_SEARCH)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .spotlightAnchor(TrainingAnchorIds.STOCK_SEARCH),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = SurfaceWhite,
                        unfocusedContainerColor = SurfaceWhite,
                        focusedBorderColor = PrimaryEmerald,
                        unfocusedBorderColor = Outline,
                    ),
                    label = { Text(copy(Copy.SEARCH)) },
                    singleLine = true,
                    leadingIcon = { PosIcon(Glyph.SEARCH, tint = Muted) },
                )
            }
            if (products.isEmpty()) {
                item { PosEmptyState(Glyph.BOX, copy(Copy.NO_PRODUCTS)) }
            }
            items(products, key = { it.id.value }, contentType = { "training-stock-product" }) { product ->
                PosCard(padding = PaddingValues(16.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(language.text(product.name), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Text(language.text(product.detail), color = Muted, style = MaterialTheme.typography.bodySmall)
                            Text(
                                "${copy(Copy.BARCODE)}: ${BilingualRtlFormatting.isolateCode(product.barcode)}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = Muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            language.money(product.unitPrice),
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = Forest,
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill(copy(Copy.AVAILABLE, language.digits(product.available.toString())))
                        PosSecondaryButton(
                            text = posText(Res.string.pos_w19_trns_quick_stock_in_btn_en, Res.string.pos_w19_trns_quick_stock_in_btn_ar),
                            onClick = {
                                if (sandbox.quickStockIn(product.id, 10)) {
                                    onAnchorInteracted?.invoke(TrainingAnchorIds.STOCK_QUICK_IN)
                                    feedback = posResolvedText(
                                        language,
                                        Res.string.pos_w19_trns_stock_adjusted_msg_en,
                                        Res.string.pos_w19_trns_stock_adjusted_msg_ar,
                                        language.digits("10"),
                                        language.text(product.name),
                                    )
                                }
                            },
                            glyph = Glyph.PLUS,
                        )
                    }
                }
            }
            item {
                PosPrimaryButton(
                    text = copy(Copy.COUNT_STOCK),
                    onClick = {
                        products.firstOrNull()?.let { sandbox.quickStockIn(it.id, 10) }
                        onAnchorInteracted?.invoke(TrainingAnchorIds.STOCK_QUICK_IN)
                        feedback = posResolvedText(
                            language,
                            Res.string.pos_w19_trns_stock_count_done_msg_en,
                            Res.string.pos_w19_trns_stock_count_done_msg_ar,
                            language.digits(products.size.toString()),
                        )
                    },
                    glyph = Glyph.CHECK_CIRCLE,
                    modifier = Modifier
                        .fillMaxWidth()
                        .spotlightAnchor(TrainingAnchorIds.STOCK_QUICK_IN),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReportsScreen() {
    val language = LocalAppLanguage.current
    val sandbox = remember { TrainingWorkspace.currentSandbox() }
    val sandboxState by sandbox.state.collectAsState()
    val onAnchorInteracted = LocalOnTrainingAnchorInteracted.current
    var selectedTab by remember { mutableIntStateOf(0) }
    val rangeMultiplier = when (sandboxState.reportRange) {
        TrainingReportRange.TODAY -> 1L
        TrainingReportRange.WEEK -> 7L
        TrainingReportRange.MONTH -> 30L
    }
    val currency = sandboxState.currency

    Page {
        SectionHeading(copy(Copy.REPORTS_TITLE), copy(Copy.REPORTS_HELP))
        PosTabBar(
            tabs = listOf(
                PosTabItem("sales", copy(Copy.SALES_REPORT), glyph = Glyph.CHART),
                PosTabItem("cash", copy(Copy.CASH_REPORT), glyph = Glyph.WALLET),
                PosTabItem("stock", copy(Copy.STOCK_REPORT), glyph = Glyph.BOX),
            ),
            selectedIndex = selectedTab,
            onSelect = { idx ->
                selectedTab = idx
                onAnchorInteracted?.invoke(TrainingAnchorIds.REPORTS_TABS)
            },
            modifier = Modifier.spotlightAnchor(TrainingAnchorIds.REPORTS_TABS),
        )
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .spotlightAnchor(TrainingAnchorIds.REPORTS_DATE_RANGE),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PosChip(
                selected = sandboxState.reportRange == TrainingReportRange.TODAY,
                onClick = {
                    sandbox.setReportRange(TrainingReportRange.TODAY)
                    onAnchorInteracted?.invoke(TrainingAnchorIds.REPORTS_DATE_RANGE)
                },
                label = posText(Res.string.pos_w19_trns_range_today_en, Res.string.pos_w19_trns_range_today_ar),
            )
            PosChip(
                selected = sandboxState.reportRange == TrainingReportRange.WEEK,
                onClick = {
                    sandbox.setReportRange(TrainingReportRange.WEEK)
                    onAnchorInteracted?.invoke(TrainingAnchorIds.REPORTS_DATE_RANGE)
                },
                label = posText(Res.string.pos_w19_trns_range_week_en, Res.string.pos_w19_trns_range_week_ar),
            )
            PosChip(
                selected = sandboxState.reportRange == TrainingReportRange.MONTH,
                onClick = {
                    sandbox.setReportRange(TrainingReportRange.MONTH)
                    onAnchorInteracted?.invoke(TrainingAnchorIds.REPORTS_DATE_RANGE)
                },
                label = posText(Res.string.pos_w19_trns_range_month_en, Res.string.pos_w19_trns_range_month_ar),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            KpiMetricTile(
                label = posText(Res.string.pos_w19_trns_kpi_gross_sales_en, Res.string.pos_w19_trns_kpi_gross_sales_ar),
                value = language.money(Money(currency, sandboxState.grossSalesMinor * rangeMultiplier)),
                accent = true,
                modifier = Modifier.weight(1f),
            )
            KpiMetricTile(
                label = posText(Res.string.pos_w19_trns_kpi_orders_count_en, Res.string.pos_w19_trns_kpi_orders_count_ar),
                value = language.digits((sandboxState.orders.size * rangeMultiplier.toInt()).toString()),
                modifier = Modifier.weight(1f),
            )
            KpiMetricTile(
                label = posText(Res.string.pos_w19_trns_kpi_low_stock_en, Res.string.pos_w19_trns_kpi_low_stock_ar),
                value = language.digits(sandboxState.lowStockCount.toString()),
                modifier = Modifier.weight(1f),
            )
        }
        sandboxState.lastExportReportLabel?.let { exported ->
            Notice(
                posText(
                    Res.string.pos_w19_trns_export_done_msg_en,
                    Res.string.pos_w19_trns_export_done_msg_ar,
                    language.text(exported),
                ),
                info = true,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        val activeReportCard = when (selectedTab) {
            0 -> Copy.SALES_REPORT to Copy.SALES_REPORT_BODY
            1 -> Copy.CASH_REPORT to Copy.CASH_REPORT_BODY
            else -> Copy.STOCK_REPORT to Copy.STOCK_REPORT_BODY
        }
        CapabilityCard(activeReportCard.first, activeReportCard.second, Glyph.CHART)
        PosPrimaryButton(
            text = copy(Copy.EXPORT_REPORT),
            onClick = {
                val reportLabel = when (selectedTab) {
                    0 -> posBilingualText(Res.string.sales_report_en, Res.string.sales_report_ar)
                    1 -> posBilingualText(Res.string.cash_report_en, Res.string.cash_report_ar)
                    else -> posBilingualText(Res.string.stock_report_en, Res.string.stock_report_ar)
                }
                sandbox.simulateReportExport(reportLabel)
                onAnchorInteracted?.invoke(TrainingAnchorIds.REPORTS_EXPORT)
            },
            glyph = Glyph.DOWNLOAD,
            modifier = Modifier.spotlightAnchor(TrainingAnchorIds.REPORTS_EXPORT),
        )
    }
}

private val setupTitles = listOf(Copy.SETUP_0, Copy.SETUP_1, Copy.SETUP_2, Copy.SETUP_3, Copy.SETUP_4, Copy.SETUP_5, Copy.SETUP_6, Copy.SETUP_7)
private val setupBodies = listOf(Copy.SETUP_0_BODY, Copy.SETUP_1_BODY, Copy.SETUP_2_BODY, Copy.SETUP_3_BODY, Copy.SETUP_4_BODY, Copy.SETUP_5_BODY, Copy.SETUP_6_BODY, Copy.SETUP_7_BODY)

@Composable
internal fun SetupScreen(platform: PlatformCapabilities, open: (Int) -> Unit) {
    val language = LocalAppLanguage.current
    val sandbox = remember { TrainingWorkspace.currentSandbox() }
    val sandboxState by sandbox.state.collectAsState()
    val onAnchorInteracted = LocalOnTrainingAnchorInteracted.current
    var resetNotice by remember { mutableStateOf(false) }

    Page {
        SectionHeading(copy(Copy.SETUP_TITLE), copy(Copy.SETUP_HELP))
        SandboxHeaderMetaRow()
        if (resetNotice) {
            Notice(
                posText(Res.string.pos_w19_trns_reset_demo_done_en, Res.string.pos_w19_trns_reset_demo_done_ar),
                info = true,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Notice(copy(if (platform.family == PlatformFamily.IOS) Copy.IOS_HOST_NOTICE else Copy.PLATFORM_NOTICE), info = true, screen = "training.setup")

        // Separate spotlight anchors cleanly: SETTINGS_STORE_MODE on the Store Mode card,
        // ONBOARDING_WIZARD_CARD on the Master & Onboarding Simulation card.
        PosCard(modifier = Modifier.spotlightAnchor(TrainingAnchorIds.SETTINGS_STORE_MODE)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CardHeading(
                    posText(
                        Res.string.pos_w18_trn_sandbox_store_mode_title_en,
                        Res.string.pos_w18_trn_sandbox_store_mode_title_ar,
                    ),
                    modifier = Modifier.weight(1f),
                )
                StatusPill(
                    text = if (sandboxState.operatingMode == TrainingOperatingMode.TEAM) {
                        posText(Res.string.pos_w18_trn_sandbox_team_chip_en, Res.string.pos_w18_trn_sandbox_team_chip_ar)
                    } else {
                        posText(Res.string.pos_w18_trn_sandbox_solo_chip_en, Res.string.pos_w18_trn_sandbox_solo_chip_ar)
                    },
                    info = sandboxState.operatingMode == TrainingOperatingMode.SOLO,
                )
            }
            Text(
                posText(
                    Res.string.pos_w18_trn_sandbox_store_mode_body_en,
                    Res.string.pos_w18_trn_sandbox_store_mode_body_ar,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = Muted,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .spotlightAnchor(TrainingAnchorIds.ONBOARDING_STEP_MODE),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PosChip(
                    selected = sandboxState.operatingMode == TrainingOperatingMode.SOLO,
                    onClick = {
                        sandbox.setOperatingMode(TrainingOperatingMode.SOLO)
                        onAnchorInteracted?.invoke(TrainingAnchorIds.SETTINGS_STORE_MODE)
                    },
                    label = posText(Res.string.pos_w18_trn_sandbox_solo_chip_en, Res.string.pos_w18_trn_sandbox_solo_chip_ar),
                )
                PosChip(
                    selected = sandboxState.operatingMode == TrainingOperatingMode.TEAM,
                    onClick = {
                        sandbox.setOperatingMode(TrainingOperatingMode.TEAM)
                        onAnchorInteracted?.invoke(TrainingAnchorIds.SETTINGS_STORE_MODE)
                    },
                    label = posText(Res.string.pos_w18_trn_sandbox_team_chip_en, Res.string.pos_w18_trn_sandbox_team_chip_ar),
                )
            }
            PosSecondaryButton(
                text = posText(
                    Res.string.pos_w18_trn_sandbox_reopen_wizard_en,
                    Res.string.pos_w18_trn_sandbox_reopen_wizard_ar,
                ),
                onClick = {
                    sandbox.reopenIntro()
                    onAnchorInteracted?.invoke(TrainingAnchorIds.SETTINGS_REOPEN_ONBOARDING)
                },
                glyph = Glyph.COMPASS,
                modifier = Modifier.spotlightAnchor(TrainingAnchorIds.SETTINGS_REOPEN_ONBOARDING),
            )
        }

        Box(Modifier.fillMaxWidth().spotlightAnchor(TrainingAnchorIds.ONBOARDING_WIZARD_CARD)) {
            SimulatedMasterAndPairingPanel(
                sandbox = sandbox,
                onAnchorInteracted = onAnchorInteracted,
                onResetDemo = {
                    TrainingWorkspace.currentWorkspace()?.resetDemoData() ?: sandbox.resetDemoData(keepIntroDismissed = true)
                    resetNotice = true
                },
            )
        }

        setupTitles.forEachIndexed { index, title ->
            val stepAnchor = when (index) {
                0 -> TrainingAnchorIds.SETUP_CREATE_STORE
                1 -> TrainingAnchorIds.SETUP_STORE_STATUS
                2 -> TrainingAnchorIds.SETUP_ADD_DEVICE
                3 -> TrainingAnchorIds.SETUP_ADD_EMPLOYEE
                4 -> TrainingAnchorIds.SETTINGS_BACKGROUND_GRACE
                5 -> TrainingAnchorIds.SETTINGS_HARDWARE
                else -> null
            }
            Surface(
                onClick = {
                    stepAnchor?.let { onAnchorInteracted?.invoke(it) }
                    open(index)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .visibleKeyboardFocus()
                    .let { mod -> if (stepAnchor != null) mod.spotlightAnchor(stepAnchor) else mod },
                color = SurfaceWhite,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Outline),
                shadowElevation = 1.dp,
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(color = Mint, shape = RoundedCornerShape(10.dp)) {
                        Text(
                            language.digits((index + 1).toString().padStart(2, '0')),
                            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            color = OnMint,
                            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(copy(title), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(copy(Copy.INTERACTIVE_TRAINING), color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    PosIcon(Glyph.CHEVRON_RIGHT, tint = Muted)
                }
            }
        }
        PosPrimaryButton(
            text = posText(Res.string.pos_w19_trns_recreate_store_btn_en, Res.string.pos_w19_trns_recreate_store_btn_ar),
            onClick = {
                sandbox.simulateMasterLaunch()
                onAnchorInteracted?.invoke(TrainingAnchorIds.SETUP_OPEN_REGISTER)
            },
            glyph = Glyph.CHECK_CIRCLE,
            modifier = Modifier
                .fillMaxWidth()
                .spotlightAnchor(TrainingAnchorIds.SETUP_OPEN_REGISTER),
        )
    }
}

@Composable
internal fun SetupStepScreen(step: Int, training: Boolean, state: EntryPresentation, change: ((EntryPresentation) -> EntryPresentation) -> Unit) {
    Page {
        SectionHeading(copy(setupTitles[step]))
        StatusPill(
            if (training) copy(Copy.TRAINING)
            else posText(Res.string.pos_ops_area_unavailable_en, Res.string.pos_ops_area_unavailable_ar),
            caution = true,
        )
        PosCard {
            Text(copy(setupBodies[step]), style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
            if (step == 2) Notice(copy(Copy.IOS_HOST_NOTICE), info = true, screen = "training.setup_step")
            HorizontalDivider(color = Outline)
            Surface(color = SurfaceSubtle, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, Outline)) {
                Row(
                    Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val label = copy(Copy.REHEARSAL_REVIEWED)
                    Checkbox(
                        checked = step in state.rehearsalChecks,
                        enabled = training,
                        onCheckedChange = { checked ->
                            change { it.copy(rehearsalChecks = if (checked) it.rehearsalChecks + step else it.rehearsalChecks - step) }
                        },
                        modifier = Modifier.touchTarget().semantics { contentDescription = label },
                    )
                    Text(label, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                }
            }
        }
        Notice(copy(Copy.SETUP_HELP))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CompanyScreen(area: AppArea, training: TrainingWorkspace?) {
    if (training == null) {
        LiveUnavailableScreen(area)
        return
    }
    val language = LocalAppLanguage.current
    val sandbox = training.sandbox
    val state by sandbox.state.collectAsState()
    val onAnchorInteracted = LocalOnTrainingAnchorInteracted.current

    Page {
        SectionHeading(areaTitle(area), language.text(state.storeName))
        SandboxHeaderMetaRow()
        when (area) {
            AppArea.CATALOG -> {
                var newName by remember { mutableStateOf("") }
                var newPrice by remember { mutableStateOf("45.00") }
                var addedMsg by remember { mutableStateOf<String?>(null) }
                addedMsg?.let { Notice(it, info = true) }
                PosCard(modifier = Modifier.spotlightAnchor(TrainingAnchorIds.CATALOG_QUICK_ADD)) {
                    CardHeading(
                        posText(Res.string.pos_w19_trns_catalog_add_title_en, Res.string.pos_w19_trns_catalog_add_title_ar),
                    )
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it.take(80) },
                        label = { Text(posText(Res.string.pos_w19_trns_product_name_label_en, Res.string.pos_w19_trns_product_name_label_ar)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = newPrice,
                        onValueChange = { newPrice = it.take(12) },
                        label = { Text(posText(Res.string.pos_w19_trns_product_price_label_en, Res.string.pos_w19_trns_product_price_label_ar)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val parsedMinor = parseTrainingCash(newPrice)
                    PosPrimaryButton(
                        text = posText(Res.string.pos_w19_trns_add_product_btn_en, Res.string.pos_w19_trns_add_product_btn_ar),
                        onClick = {
                            val minor = parsedMinor ?: return@PosPrimaryButton
                            val created = sandbox.addProduct(newName, minor, TrainingCategory.CAFE)
                            if (created != null) {
                                onAnchorInteracted?.invoke(TrainingAnchorIds.CATALOG_QUICK_ADD)
                                onAnchorInteracted?.invoke(TrainingAnchorIds.CATALOG_DETAILED_ADD)
                                addedMsg = posResolvedText(
                                    language,
                                    Res.string.pos_w19_trns_product_added_msg_en,
                                    Res.string.pos_w19_trns_product_added_msg_ar,
                                    language.text(created.name),
                                )
                                newName = ""
                            }
                        },
                        enabled = newName.isNotBlank() && parsedMinor != null,
                        glyph = Glyph.PLUS,
                        modifier = Modifier.fillMaxWidth().spotlightAnchor(TrainingAnchorIds.CATALOG_DETAILED_ADD),
                    )
                }
                state.products.take(8).forEach { product ->
                    PosCard(padding = PaddingValues(16.dp)) {
                        TotalRow(language.text(product.name), language.money(product.unitPrice))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(language.text(product.detail), style = MaterialTheme.typography.bodySmall, color = Muted)
                            StatusPill(copy(Copy.AVAILABLE, language.digits(product.available.toString())))
                        }
                    }
                }
            }
            AppArea.PURCHASING -> {
                var tabIndex by remember { mutableIntStateOf(0) }
                var supplierInput by remember { mutableStateOf("") }
                var feedback by remember { mutableStateOf<String?>(null) }
                PosTabBar(
                    tabs = listOf(
                        PosTabItem("suppliers", posText(Res.string.pos_w19_trns_suppliers_tab_en, Res.string.pos_w19_trns_suppliers_tab_ar), glyph = Glyph.PERSON),
                        PosTabItem("receiving", posText(Res.string.pos_w19_trns_receiving_tab_en, Res.string.pos_w19_trns_receiving_tab_ar), glyph = Glyph.BOX),
                    ),
                    selectedIndex = tabIndex,
                    onSelect = { idx ->
                        tabIndex = idx
                        onAnchorInteracted?.invoke(TrainingAnchorIds.PURCHASING_TABS)
                    },
                    modifier = Modifier.spotlightAnchor(TrainingAnchorIds.PURCHASING_TABS),
                )
                feedback?.let { Notice(it, info = true) }
                if (tabIndex == 0) {
                    PosCard(modifier = Modifier.spotlightAnchor(TrainingAnchorIds.PURCHASING_ADD_SUPPLIER)) {
                        CardHeading(posText(Res.string.pos_w19_trns_add_supplier_btn_en, Res.string.pos_w19_trns_add_supplier_btn_ar))
                        OutlinedTextField(
                            value = supplierInput,
                            onValueChange = { supplierInput = it.take(80) },
                            label = { Text(posText(Res.string.pos_w19_trns_supplier_name_label_en, Res.string.pos_w19_trns_supplier_name_label_ar)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        PosPrimaryButton(
                            text = posText(Res.string.pos_w19_trns_add_supplier_btn_en, Res.string.pos_w19_trns_add_supplier_btn_ar),
                            onClick = {
                                val created = sandbox.addSupplier(supplierInput)
                                if (created != null) {
                                    onAnchorInteracted?.invoke(TrainingAnchorIds.PURCHASING_ADD_SUPPLIER)
                                    feedback = posResolvedText(
                                        language,
                                        Res.string.pos_w19_trns_supplier_added_msg_en,
                                        Res.string.pos_w19_trns_supplier_added_msg_ar,
                                        language.text(created.name),
                                    )
                                    supplierInput = ""
                                }
                            },
                            enabled = supplierInput.isNotBlank(),
                            glyph = Glyph.PLUS,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    state.suppliers.forEach { supplier ->
                        PosCard(padding = PaddingValues(16.dp)) {
                            Text(language.text(supplier.name), style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        }
                    }
                } else {
                    Column(
                        Modifier.fillMaxWidth().spotlightAnchor(TrainingAnchorIds.PURCHASING_RECEIVING),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        state.purchaseOrders.forEach { po ->
                            PosCard(padding = PaddingValues(16.dp)) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "#${language.digits(po.number.toString())} · ${language.text(po.supplierName)}",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = TextPrimary,
                                        )
                                    }
                                    StatusPill(
                                        text = if (po.received) {
                                            posText(Res.string.pos_w19_trns_po_received_pill_en, Res.string.pos_w19_trns_po_received_pill_ar)
                                        } else {
                                            posText(Res.string.pos_w19_trns_po_pending_pill_en, Res.string.pos_w19_trns_po_pending_pill_ar)
                                        },
                                        caution = !po.received,
                                    )
                                }
                                if (!po.received) {
                                    PosPrimaryButton(
                                        text = posText(Res.string.pos_w19_trns_receive_po_btn_en, Res.string.pos_w19_trns_receive_po_btn_ar),
                                        onClick = {
                                            sandbox.receivePurchaseOrder(po.id)
                                            onAnchorInteracted?.invoke(TrainingAnchorIds.PURCHASING_RECEIVING)
                                        },
                                        glyph = Glyph.CHECK_CIRCLE,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            AppArea.PEOPLE -> {
                var tabIndex by remember { mutableIntStateOf(0) }
                var empName by remember { mutableStateOf("") }
                var feedback by remember { mutableStateOf<String?>(null) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosChip(
                        selected = tabIndex == 0,
                        onClick = {
                            tabIndex = 0
                            onAnchorInteracted?.invoke(TrainingAnchorIds.PEOPLE_STAFF_TAB)
                        },
                        label = posText(Res.string.pos_w19_trns_staff_tab_en, Res.string.pos_w19_trns_staff_tab_ar),
                        modifier = Modifier.spotlightAnchor(TrainingAnchorIds.PEOPLE_STAFF_TAB),
                    )
                    PosChip(
                        selected = tabIndex == 1,
                        onClick = {
                            tabIndex = 1
                            onAnchorInteracted?.invoke(TrainingAnchorIds.PEOPLE_ROLES_TAB)
                        },
                        label = posText(Res.string.pos_w19_trns_roles_tab_en, Res.string.pos_w19_trns_roles_tab_ar),
                        modifier = Modifier.spotlightAnchor(TrainingAnchorIds.PEOPLE_ROLES_TAB),
                    )
                }
                feedback?.let { Notice(it, info = true) }
                if (tabIndex == 0) {
                    PosCard {
                        CardHeading(posText(Res.string.pos_w19_trns_add_employee_btn_en, Res.string.pos_w19_trns_add_employee_btn_ar))
                        OutlinedTextField(
                            value = empName,
                            onValueChange = { empName = it.take(80) },
                            label = { Text(posText(Res.string.pos_w19_trns_employee_name_label_en, Res.string.pos_w19_trns_employee_name_label_ar)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        PosPrimaryButton(
                            text = posText(Res.string.pos_w19_trns_add_employee_btn_en, Res.string.pos_w19_trns_add_employee_btn_ar),
                            onClick = {
                                val created = sandbox.addStaffMember(empName, TrainingStaffRole.CASHIER)
                                if (created != null) {
                                    feedback = posResolvedText(
                                        language,
                                        Res.string.pos_w19_trns_employee_added_msg_en,
                                        Res.string.pos_w19_trns_employee_added_msg_ar,
                                        language.text(created.name),
                                    )
                                    empName = ""
                                }
                            },
                            enabled = empName.isNotBlank(),
                            glyph = Glyph.PERSON,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    state.staff.forEach { member ->
                        PosCard(padding = PaddingValues(14.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(language.text(member.name), style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                StatusPill(staffRoleLabel(member.role), info = true)
                            }
                        }
                    }
                } else {
                    TrainingStaffRole.entries.forEach { role ->
                        PosCard(padding = PaddingValues(16.dp)) {
                            Text(staffRoleLabel(role), style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                            Text(copy(Copy.PEOPLE_BODY), style = MaterialTheme.typography.bodySmall, color = Muted)
                        }
                    }
                }
                HorizontalDivider(color = Outline)
                SimulatedMasterAndPairingPanel(
                    sandbox = sandbox,
                    onAnchorInteracted = onAnchorInteracted,
                    onResetDemo = { training.resetDemoData() },
                )
            }
            AppArea.DEVICES -> {
                PosCard(modifier = Modifier.spotlightAnchor(TrainingAnchorIds.DEVICES_SOLO_MODE_SWITCH)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        CardHeading(
                            posText(Res.string.pos_w18_trn_sandbox_store_mode_title_en, Res.string.pos_w18_trn_sandbox_store_mode_title_ar),
                            modifier = Modifier.weight(1f),
                        )
                        StatusPill(
                            text = if (state.operatingMode == TrainingOperatingMode.TEAM) {
                                posText(Res.string.pos_w18_trn_sandbox_team_chip_en, Res.string.pos_w18_trn_sandbox_team_chip_ar)
                            } else {
                                posText(Res.string.pos_w18_trn_sandbox_solo_chip_en, Res.string.pos_w18_trn_sandbox_solo_chip_ar)
                            },
                            info = state.operatingMode == TrainingOperatingMode.SOLO,
                        )
                    }
                    PosSecondaryButton(
                        text = if (state.operatingMode == TrainingOperatingMode.SOLO) {
                            posText(Res.string.pos_w18_trn_sandbox_switch_team_btn_en, Res.string.pos_w18_trn_sandbox_switch_team_btn_ar)
                        } else {
                            posText(Res.string.pos_w18_trn_sandbox_solo_chip_en, Res.string.pos_w18_trn_sandbox_solo_chip_ar)
                        },
                        onClick = {
                            sandbox.toggleOperatingMode()
                            onAnchorInteracted?.invoke(TrainingAnchorIds.DEVICES_SOLO_MODE_SWITCH)
                        },
                        glyph = Glyph.DEVICES,
                    )
                }
                Box(Modifier.fillMaxWidth().spotlightAnchor(TrainingAnchorIds.DEVICES_PAIR_NEW)) {
                    SimulatedMasterAndPairingPanel(
                        sandbox = sandbox,
                        modifier = Modifier.spotlightAnchor(TrainingAnchorIds.SETUP_MANAGE_DEVICES),
                        onAnchorInteracted = onAnchorInteracted,
                        onResetDemo = { training.resetDemoData() },
                    )
                }
            }
            else -> {
                PosCard(modifier = Modifier.spotlightAnchor(TrainingAnchorIds.SETTINGS_STORE_MODE)) {
                    CardHeading(posText(Res.string.pos_w18_trn_sandbox_store_mode_title_en, Res.string.pos_w18_trn_sandbox_store_mode_title_ar))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosChip(
                            selected = state.operatingMode == TrainingOperatingMode.SOLO,
                            onClick = { sandbox.setOperatingMode(TrainingOperatingMode.SOLO) },
                            label = posText(Res.string.pos_w18_trn_sandbox_solo_chip_en, Res.string.pos_w18_trn_sandbox_solo_chip_ar),
                        )
                        PosChip(
                            selected = state.operatingMode == TrainingOperatingMode.TEAM,
                            onClick = { sandbox.setOperatingMode(TrainingOperatingMode.TEAM) },
                            label = posText(Res.string.pos_w18_trn_sandbox_team_chip_en, Res.string.pos_w18_trn_sandbox_team_chip_ar),
                        )
                    }
                    PosSecondaryButton(
                        text = posText(Res.string.pos_w18_trn_sandbox_reopen_wizard_en, Res.string.pos_w18_trn_sandbox_reopen_wizard_ar),
                        onClick = { sandbox.reopenIntro() },
                        glyph = Glyph.COMPASS,
                        modifier = Modifier.spotlightAnchor(TrainingAnchorIds.SETTINGS_REOPEN_ONBOARDING),
                    )
                }
                PosCard(modifier = Modifier.spotlightAnchor(TrainingAnchorIds.SETTINGS_BACKGROUND_GRACE)) {
                    CardHeading(posText(Res.string.pos_w19_trns_grace_label_en, Res.string.pos_w19_trns_grace_label_ar))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosChip(
                            selected = state.backgroundGraceMinutes == 5,
                            onClick = { sandbox.setBackgroundGraceMinutes(5) },
                            label = posText(Res.string.pos_w19_trns_grace_5m_en, Res.string.pos_w19_trns_grace_5m_ar),
                        )
                        PosChip(
                            selected = state.backgroundGraceMinutes == 15,
                            onClick = { sandbox.setBackgroundGraceMinutes(15) },
                            label = posText(Res.string.pos_w19_trns_grace_15m_en, Res.string.pos_w19_trns_grace_15m_ar),
                        )
                    }
                }
                PosCard(modifier = Modifier.spotlightAnchor(TrainingAnchorIds.SETTINGS_HARDWARE)) {
                    Text(
                        posText(Res.string.pos_w19_trns_hardware_demo_msg_en, Res.string.pos_w19_trns_hardware_demo_msg_ar),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Muted,
                    )
                }
                PosSecondaryButton(
                    text = posText(Res.string.pos_w19_trns_reset_demo_btn_en, Res.string.pos_w19_trns_reset_demo_btn_ar),
                    onClick = { training.resetDemoData() },
                    glyph = Glyph.REFRESH,
                    modifier = Modifier.fillMaxWidth().testTag(TrainingSandboxTestTags.RESET_DEMO_BUTTON),
                )
            }
        }
    }
}

@Composable
private fun SandboxHeaderMetaRow() {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusPill(
            text = posText(
                Res.string.pos_w18_trn_sandbox_live_sync_en,
                Res.string.pos_w18_trn_sandbox_live_sync_ar,
            ),
            info = true,
            modifier = Modifier.spotlightAnchor(TrainingAnchorIds.SHELL_LIVE_SYNC_STATUS),
        )
        PosInfoDetailsButton(
            title = posText(
                Res.string.pos_w18_trn_sandbox_tech_info_title_en,
                Res.string.pos_w18_trn_sandbox_tech_info_title_ar,
            ),
            subtitle = posText(
                Res.string.pos_w18_trn_sandbox_tech_info_sub_en,
                Res.string.pos_w18_trn_sandbox_tech_info_sub_ar,
            ),
            entries = listOf(
                PosTechnicalDetailEntry(
                    label = posText(
                        Res.string.pos_w18_trn_sandbox_tech_mode_label_en,
                        Res.string.pos_w18_trn_sandbox_tech_mode_label_ar,
                    ),
                    value = posText(
                        Res.string.pos_w18_trn_sandbox_tech_mode_val_en,
                        Res.string.pos_w18_trn_sandbox_tech_mode_val_ar,
                    ),
                    monospace = false,
                ),
                PosTechnicalDetailEntry(
                    label = posText(
                        Res.string.pos_w18_trn_sandbox_tech_sync_label_en,
                        Res.string.pos_w18_trn_sandbox_tech_sync_label_ar,
                    ),
                    value = posText(
                        Res.string.pos_w18_trn_sandbox_tech_sync_val_en,
                        Res.string.pos_w18_trn_sandbox_tech_sync_val_ar,
                    ),
                    monospace = false,
                ),
            ),
            closeLabel = posText(Res.string.pos_w18_trn_sandbox_close_en, Res.string.pos_w18_trn_sandbox_close_ar),
            copyLabel = posText(Res.string.pos_w18_trn_sandbox_copy_en, Res.string.pos_w18_trn_sandbox_copy_ar),
            copiedLabel = posText(Res.string.pos_w18_trn_sandbox_copied_en, Res.string.pos_w18_trn_sandbox_copied_ar),
            modifier = Modifier.spotlightAnchor(TrainingAnchorIds.SHELL_TECHNICAL_INFO),
        )
    }
}

@Composable
private fun CapabilityCard(title: Copy, body: Copy, glyph: Glyph) {
    PosCard {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(color = SurfaceSubtle, shape = RoundedCornerShape(10.dp)) {
                PosIcon(glyph, tint = Forest, modifier = Modifier.padding(10.dp).size(20.dp))
            }
            CardHeading(copy(title), modifier = Modifier.weight(1f))
            StatusPill(copy(Copy.INTERACTIVE_TRAINING), caution = true)
        }
        Text(copy(body), style = MaterialTheme.typography.bodyMedium, color = Muted)
    }
}
