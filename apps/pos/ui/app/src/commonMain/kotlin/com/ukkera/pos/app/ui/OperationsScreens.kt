package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.EntryPresentation
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.PlatformCapabilities
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.training.TrainingAnchorIds
import com.ukkera.pos.app.training.TrainingWorkspace
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.app.resources.*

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

private val exampleOrders = listOf(
    DomainId("00000000-0000-4000-8000-000000000101"),
    DomainId("00000000-0000-4000-8000-000000000102"),
    DomainId("00000000-0000-4000-8000-000000000103"),
)

@Composable
internal fun OrdersScreen(open: (DomainId) -> Unit) {
    val language = LocalAppLanguage.current
    Page {
        SectionHeading(copy(Copy.ORDERS_TITLE), copy(Copy.ORDERS_HELP))
        StatusPill(copy(Copy.SAMPLE_OVERVIEW), caution = true)
        Column(
            modifier = Modifier.fillMaxWidth().spotlightAnchor(TrainingAnchorIds.ORDERS_LIST),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            exampleOrders.forEachIndexed { index, id ->
                Surface(
                    onClick = { open(id) },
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
                            Text(
                                copy(Copy.EXAMPLE_ORDER, language.digits((index + 1).toString().padStart(3, '0'))),
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                            Text(
                                copy(listOf(Copy.COUNTER_SALE, Copy.TABLE_ORDER, Copy.DELIVERY_ORDER)[index]),
                                style = MaterialTheme.typography.bodySmall,
                                color = Muted,
                            )
                            StatusPill(
                                copy(listOf(Copy.DRAFT_STATUS, Copy.WAITING_STATUS, Copy.OUTCOME_STATUS)[index]),
                                caution = index != 0,
                            )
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
                onClick = { open(exampleOrders[1]) },
                glyph = Glyph.CHECK_CIRCLE,
                modifier = Modifier.spotlightAnchor(TrainingAnchorIds.ORDERS_KITCHEN_BUMP),
            )
        }
        PosCard {
            CardHeading(posText(Res.string.pos_w17_trn_sandbox_returns_title_en, Res.string.pos_w17_trn_sandbox_returns_title_ar))
            PosSecondaryButton(
                text = posText(Res.string.pos_w17_trn_sandbox_returns_btn_en, Res.string.pos_w17_trn_sandbox_returns_btn_ar),
                onClick = { open(exampleOrders[0]) },
                glyph = Glyph.ORDER,
                modifier = Modifier.spotlightAnchor(TrainingAnchorIds.ORDERS_RETURNS),
            )
        }
        Notice(copy(Copy.RECOVER_BEFORE_RETRY), info = true)
    }
}

@Composable
internal fun OrderDetailScreen(id: DomainId) {
    val index = exampleOrders.indexOf(id)
    if (index < 0) { LiveUnavailableScreen(AppArea.ORDERS); return }
    val language = LocalAppLanguage.current
    Page {
        SectionHeading(copy(Copy.EXAMPLE_ORDER, language.digits((index + 1).toString().padStart(3, '0'))), copy(Copy.ORDERS_HELP))
        StatusPill(copy(listOf(Copy.DRAFT_STATUS, Copy.WAITING_STATUS, Copy.OUTCOME_STATUS)[index]), caution = true)
        Notice(copy(Copy.QUOTE_NOT_RECEIPT))
        PosCard {
            CardHeading(copy(Copy.ORDER_BASKET))
            TrainingWorkspace.products.take(2).forEach { product ->
                TotalRow(language.text(product.name), language.money(product.unitPrice))
            }
            HorizontalDivider(color = Outline)
            TotalRow(copy(Copy.TOTAL), language.money(Money(Currency.EGP, 12050)), prominent = true)
        }
        Notice(copy(Copy.RECOVER_BEFORE_RETRY), info = true)
        PosPrimaryButton(text = copy(Copy.CHECK_OUTCOME), onClick = {}, enabled = false)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DrawerScreen(state: EntryPresentation, change: ((EntryPresentation) -> EntryPresentation) -> Unit) {
    val language = LocalAppLanguage.current
    val count = parseTrainingCash(state.countedCash)
    var selectedDrawerTab by remember { mutableIntStateOf(0) }
    Page {
        SectionHeading(copy(Copy.DRAWER_TITLE), copy(Copy.DRAWER_HELP))
        StatusPill(copy(Copy.INTERACTIVE_TRAINING), caution = true)
        PosTabBar(
            tabs = listOf(
                PosTabItem("shift", copy(Copy.DRAWER_TITLE), glyph = Glyph.WALLET),
                PosTabItem("safes", posText(Res.string.pos_w17_trn_m08_s02_title_en, Res.string.pos_w17_trn_m08_s02_title_ar), glyph = Glyph.SHIELD),
                PosTabItem("history", posText(Res.string.pos_w17_trn_m08_s03_title_en, Res.string.pos_w17_trn_m08_s03_title_ar), glyph = Glyph.CLOCK),
            ),
            selectedIndex = selectedDrawerTab,
            onSelect = { selectedDrawerTab = it },
            modifier = Modifier
                .spotlightAnchor(TrainingAnchorIds.DRAWER_TABS)
                .spotlightAnchor(TrainingAnchorIds.DRAWER_SAFES_TAB),
        )
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .spotlightAnchor(TrainingAnchorIds.DRAWER_HERO),
        ) {
            if (maxWidth >= 680.dp) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    KpiMetricTile(
                        label = copy(Copy.OPENING_FLOAT),
                        value = language.money(Money(Currency.EGP, 50000)),
                        modifier = Modifier.weight(1f),
                    )
                    KpiMetricTile(
                        label = copy(Copy.CASH_RECEIVED),
                        value = language.money(Money(Currency.EGP, 124000)),
                        modifier = Modifier.weight(1f),
                    )
                    KpiMetricTile(
                        label = copy(Copy.CASH_PAID_OUT),
                        value = language.money(Money(Currency.EGP, 15000)),
                        modifier = Modifier.weight(1f),
                    )
                    KpiMetricTile(
                        label = copy(Copy.EXPECTED_CASH),
                        value = language.money(Money(Currency.EGP, 159000)),
                        accent = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiMetricTile(
                            label = copy(Copy.OPENING_FLOAT),
                            value = language.money(Money(Currency.EGP, 50000)),
                            modifier = Modifier.weight(1f),
                        )
                        KpiMetricTile(
                            label = copy(Copy.CASH_RECEIVED),
                            value = language.money(Money(Currency.EGP, 124000)),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiMetricTile(
                            label = copy(Copy.CASH_PAID_OUT),
                            value = language.money(Money(Currency.EGP, 15000)),
                            modifier = Modifier.weight(1f),
                        )
                        KpiMetricTile(
                            label = copy(Copy.EXPECTED_CASH),
                            value = language.money(Money(Currency.EGP, 159000)),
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
                    onClick = {},
                    glyph = Glyph.WALLET,
                    modifier = Modifier.spotlightAnchor(TrainingAnchorIds.DRAWER_OPEN_SHIFT),
                )
                PosSecondaryButton(
                    text = posText(Res.string.pos_w17_trn_sandbox_drawer_pop_btn_en, Res.string.pos_w17_trn_sandbox_drawer_pop_btn_ar),
                    onClick = {},
                    glyph = Glyph.PLAY,
                    modifier = Modifier.spotlightAnchor(TrainingAnchorIds.DRAWER_ACTION_POP),
                )
                PosSecondaryButton(
                    text = posText(Res.string.pos_w17_trn_sandbox_drawer_in_btn_en, Res.string.pos_w17_trn_sandbox_drawer_in_btn_ar),
                    onClick = {},
                    glyph = Glyph.PLUS,
                    modifier = Modifier.spotlightAnchor(TrainingAnchorIds.DRAWER_ACTION_CASH_IN),
                )
                PosSecondaryButton(
                    text = posText(Res.string.pos_w17_trn_sandbox_drawer_out_btn_en, Res.string.pos_w17_trn_sandbox_drawer_out_btn_ar),
                    onClick = {},
                    glyph = Glyph.MINUS,
                    modifier = Modifier.spotlightAnchor(TrainingAnchorIds.DRAWER_ACTION_CASH_OUT),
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
                val variance = count - 159000
                Surface(
                    color = if (variance == 0L) Mint else AmberSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (variance == 0L) PrimaryEmerald else AmberBorder),
                ) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        TotalRow(copy(Copy.VARIANCE), language.money(Money(Currency.EGP, variance)), prominent = true)
                    }
                }
            }
            PosPrimaryButton(
                text = copy(Copy.SUBMIT_CLOSE),
                onClick = {},
                enabled = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .spotlightAnchor(TrainingAnchorIds.DRAWER_ACTION_CLOSE),
            )
            Text(copy(Copy.LIVE_FEATURE_NOTICE), style = MaterialTheme.typography.bodySmall, color = Muted)
        }
    }
}

@Composable
internal fun StockScreen(training: TrainingWorkspace, state: EntryPresentation, change: ((EntryPresentation) -> EntryPresentation) -> Unit) {
    val language = LocalAppLanguage.current
    val products = training.search(state.query, null)
    val totalUnits = remember(products) { products.sumOf { it.available } }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val pagePadding = if (maxWidth < 600.dp) 12.dp else 24.dp
        LazyColumn(
            Modifier.widthIn(max = 1040.dp).fillMaxSize().padding(pagePadding),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { SectionHeading(copy(Copy.STOCK_TITLE), copy(Copy.STOCK_HELP)) }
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
                    onValueChange = { input -> change { it.copy(query = input.take(80)) } },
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
                        Text(categoryTitle(product.category), style = MaterialTheme.typography.labelMedium, color = Muted)
                    }
                }
            }
            item {
                PosPrimaryButton(
                    text = copy(Copy.COUNT_STOCK),
                    onClick = {},
                    enabled = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .spotlightAnchor(TrainingAnchorIds.STOCK_QUICK_IN),
                )
            }
        }
    }
}

@Composable
internal fun ReportsScreen() {
    var selectedTab by remember { mutableIntStateOf(0) }
    Page {
        SectionHeading(copy(Copy.REPORTS_TITLE), copy(Copy.REPORTS_HELP))
        PosTabBar(
            tabs = listOf(
                PosTabItem("sales", copy(Copy.SALES_REPORT), glyph = Glyph.CHART),
                PosTabItem("cash", copy(Copy.CASH_REPORT), glyph = Glyph.WALLET),
                PosTabItem("stock", copy(Copy.STOCK_REPORT), glyph = Glyph.BOX),
            ),
            selectedIndex = selectedTab,
            onSelect = { selectedTab = it },
            modifier = Modifier
                .spotlightAnchor(TrainingAnchorIds.REPORTS_TABS)
                .spotlightAnchor(TrainingAnchorIds.REPORTS_DATE_RANGE),
        )
        listOf(
            Copy.SALES_REPORT to Copy.SALES_REPORT_BODY,
            Copy.CASH_REPORT to Copy.CASH_REPORT_BODY,
            Copy.STOCK_REPORT to Copy.STOCK_REPORT_BODY,
            Copy.COMPANY_REPORT to Copy.COMPANY_REPORT_BODY,
        ).forEach { (title, body) ->
            CapabilityCard(title, body, Glyph.CHART)
        }
        PosPrimaryButton(
            text = copy(Copy.EXPORT_REPORT),
            onClick = {},
            enabled = false,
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
    var sandboxTeamMode by remember { mutableStateOf(false) }
    Page {
        SectionHeading(copy(Copy.SETUP_TITLE), copy(Copy.SETUP_HELP))
        SandboxHeaderMetaRow()
        Notice(copy(if (platform.family == PlatformFamily.IOS) Copy.IOS_HOST_NOTICE else Copy.PLATFORM_NOTICE), info = true, screen = "training.setup")
        PosCard(
            modifier = Modifier
                .spotlightAnchor(TrainingAnchorIds.ONBOARDING_WIZARD_CARD)
                .spotlightAnchor(TrainingAnchorIds.SETTINGS_STORE_MODE),
        ) {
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
                    text = if (sandboxTeamMode) {
                        posText(Res.string.pos_w18_trn_sandbox_team_chip_en, Res.string.pos_w18_trn_sandbox_team_chip_ar)
                    } else {
                        posText(Res.string.pos_w18_trn_sandbox_solo_chip_en, Res.string.pos_w18_trn_sandbox_solo_chip_ar)
                    },
                    info = !sandboxTeamMode,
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
                    selected = !sandboxTeamMode,
                    onClick = { sandboxTeamMode = false },
                    label = posText(Res.string.pos_w18_trn_sandbox_solo_chip_en, Res.string.pos_w18_trn_sandbox_solo_chip_ar),
                )
                PosChip(
                    selected = sandboxTeamMode,
                    onClick = { sandboxTeamMode = true },
                    label = posText(Res.string.pos_w18_trn_sandbox_team_chip_en, Res.string.pos_w18_trn_sandbox_team_chip_ar),
                )
            }
            PosSecondaryButton(
                text = posText(
                    Res.string.pos_w18_trn_sandbox_reopen_wizard_en,
                    Res.string.pos_w18_trn_sandbox_reopen_wizard_ar,
                ),
                onClick = { open(0) },
                glyph = Glyph.COMPASS,
                modifier = Modifier.spotlightAnchor(TrainingAnchorIds.SETTINGS_REOPEN_ONBOARDING),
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
                onClick = { open(index) },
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
                        Text(copy(Copy.SAMPLE_OVERVIEW), color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    PosIcon(Glyph.CHEVRON_RIGHT, tint = Muted)
                }
            }
        }
        PosPrimaryButton(
            text = copy(Copy.GO_LIVE),
            onClick = {},
            enabled = false,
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
        PosPrimaryButton(text = copy(Copy.GO_LIVE), onClick = {}, enabled = false)
    }
}

@Composable
internal fun CompanyScreen(area: AppArea, training: TrainingWorkspace?) {
    val language = LocalAppLanguage.current
    val body = when (area) {
        AppArea.CATALOG -> Copy.CATALOG_BODY
        AppArea.PEOPLE -> Copy.PEOPLE_BODY
        AppArea.PURCHASING -> Copy.PURCHASING_BODY
        AppArea.DEVICES -> Copy.DEVICES_BODY
        else -> Copy.COMPANY_SETTINGS_BODY
    }
    Page {
        SectionHeading(areaTitle(area), copy(Copy.COMPANY_TITLE))
        SandboxHeaderMetaRow()
        Notice(copy(if (training != null) Copy.COMPANY_PREVIEW_NOTICE else Copy.LIVE_FEATURE_NOTICE))
        val primaryCardAnchor = when (area) {
            AppArea.CATALOG -> TrainingAnchorIds.CATALOG_QUICK_ADD
            AppArea.PEOPLE -> TrainingAnchorIds.PEOPLE_STAFF_TAB
            AppArea.PURCHASING -> TrainingAnchorIds.PURCHASING_TABS
            AppArea.DEVICES -> TrainingAnchorIds.DEVICES_PAIR_NEW
            else -> TrainingAnchorIds.SETTINGS_STORE_MODE
        }
        val secondaryAnchor = when (area) {
            AppArea.PEOPLE -> TrainingAnchorIds.PEOPLE_ROLES_TAB
            AppArea.PURCHASING -> TrainingAnchorIds.PURCHASING_ADD_SUPPLIER
            AppArea.DEVICES -> TrainingAnchorIds.SETUP_MANAGE_DEVICES
            AppArea.CATALOG -> TrainingAnchorIds.CATALOG_DETAILED_ADD
            else -> TrainingAnchorIds.SETTINGS_REOPEN_ONBOARDING
        }
        PosCard(
            modifier = Modifier
                .spotlightAnchor(primaryCardAnchor)
                .let { mod ->
                    if (area == AppArea.COMPANY_SETTINGS) mod.spotlightAnchor(TrainingAnchorIds.SETTINGS_BACKGROUND_GRACE) else mod
                },
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(color = Mint, shape = RoundedCornerShape(10.dp)) {
                    PosIcon(areaGlyph(area), tint = OnMint, modifier = Modifier.padding(10.dp).size(22.dp))
                }
                CardHeading(areaTitle(area), modifier = Modifier.weight(1f))
                StatusPill(
                    if (training != null) copy(Copy.SAMPLE_OVERVIEW)
                    else posText(Res.string.pos_ops_area_unavailable_en, Res.string.pos_ops_area_unavailable_ar),
                    caution = true,
                )
            }
            Text(copy(body), style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
            PosPrimaryButton(
                text = copy(if (area == AppArea.CATALOG) Copy.PUBLISH_CATALOG else Copy.EDIT_COMPANY),
                onClick = {},
                enabled = false,
                modifier = Modifier
                    .spotlightAnchor(secondaryAnchor)
                    .let { mod ->
                        when (area) {
                            AppArea.PURCHASING -> mod.spotlightAnchor(TrainingAnchorIds.PURCHASING_RECEIVING)
                            AppArea.COMPANY_SETTINGS -> mod.spotlightAnchor(TrainingAnchorIds.SETTINGS_HARDWARE)
                            else -> mod
                        }
                    },
            )
            if (area == AppArea.DEVICES && training != null) {
                PosSecondaryButton(
                    text = posText(
                        Res.string.pos_w18_trn_sandbox_switch_team_btn_en,
                        Res.string.pos_w18_trn_sandbox_switch_team_btn_ar,
                    ),
                    onClick = {},
                    glyph = Glyph.DEVICES,
                    modifier = Modifier.spotlightAnchor(TrainingAnchorIds.DEVICES_SOLO_MODE_SWITCH),
                )
            }
        }
        if (area == AppArea.CATALOG && training != null) {
            StatusPill(copy(Copy.SAMPLE_OVERVIEW), caution = true)
            TrainingWorkspace.products.take(4).forEach { product ->
                PosCard(padding = PaddingValues(16.dp)) {
                    TotalRow(language.text(product.name), language.money(product.unitPrice))
                    Text(language.text(product.detail), style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
        }
        CapabilityCard(Copy.PENDING_ACTIVATION, Copy.PENDING_ACTIVATION_BODY, Glyph.INFO)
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
            StatusPill(copy(Copy.SAMPLE_OVERVIEW), caution = true)
        }
        Text(copy(body), style = MaterialTheme.typography.bodyMedium, color = Muted)
    }
}
