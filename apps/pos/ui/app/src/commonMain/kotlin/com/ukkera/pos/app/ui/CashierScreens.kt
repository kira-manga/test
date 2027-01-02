package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.EntryPresentation
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.peripherals.LocalDecodedScanV1
import com.ukkera.pos.app.peripherals.LocalScanInputCoordinatorV1
import com.ukkera.pos.app.training.TrainingAnchorIds
import com.ukkera.pos.app.training.TrainingBasket
import com.ukkera.pos.app.training.TrainingCategory
import com.ukkera.pos.app.training.TrainingLine
import com.ukkera.pos.app.training.TrainingProduct
import com.ukkera.pos.app.training.TrainingReceipt
import com.ukkera.pos.app.training.TrainingSandboxGuidanceHost
import com.ukkera.pos.app.training.TrainingSandboxIntroCard
import com.ukkera.pos.app.training.TrainingTender
import com.ukkera.pos.app.training.TrainingTourController
import com.ukkera.pos.app.training.TrainingWorkspace
import com.ukkera.pos.types.Money
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.ukkera.pos.app.resources.*

@Composable
internal fun CashierScreen(training: TrainingWorkspace, state: EntryPresentation,
    change: ((EntryPresentation) -> EntryPresentation) -> Unit, review: () -> Unit,
    registerSearchShortcut: ((() -> Unit)?) -> Unit = {}) {
    val basket by training.basket.collectAsState()
    val sandbox = training.sandbox
    val sandboxState by sandbox.state.collectAsState()
    val onAnchorInteracted = LocalOnTrainingAnchorInteracted.current
    val searchFocus = remember { FocusRequester() }
    val catalogScroll = rememberLazyListState()
    val screenScope = rememberCoroutineScope()
    var consumedQuery: String? by remember { mutableStateOf(null) }
    var scaleScanNotice by remember { mutableStateOf<String?>(null) }
    var parkedSheetOpen by remember { mutableStateOf(false) }
    var actionFeedback by remember { mutableStateOf<String?>(null) }
    var pairingModalOpen by remember(sandbox) { mutableStateOf(false) }
    val localTourController = remember(sandbox) { TrainingTourController() }
    val scanCoordinator = remember { LocalScanInputCoordinatorV1() }
    val language = LocalAppLanguage.current
    val scan: () -> Unit = {
        if (state.query.isNotBlank() && consumedQuery != state.query) {
            consumedQuery = state.query
            val decoded = scanCoordinator.decodeSubmittedInput(state.query)
            val lookupBarcode = when (decoded) {
                is LocalDecodedScanV1.StandardBarcode -> {
                    scaleScanNotice = null
                    decoded.barcode.original
                }
                is LocalDecodedScanV1.ScaleEmbeddedWeight -> {
                    scaleScanNotice = language.text(
                        posLocalText(
                            Res.string.pos_register_scale_label_decoded_plu_kg_en,
                            Res.string.pos_register_scale_label_decoded_plu_kg_ar,
                            BilingualRtlFormatting.isolateCode(decoded.itemCode),
                            BilingualRtlFormatting.isolateCode(formatMicroKg(decoded.weightKg.scaled)),
                        ),
                    )
                    decoded.itemCode
                }
                is LocalDecodedScanV1.ScaleEmbeddedPrice -> {
                    scaleScanNotice = language.text(
                        posLocalText(
                            Res.string.pos_register_scale_price_label_decoded_plu_minor_en,
                            Res.string.pos_register_scale_price_label_decoded_plu_minor_ar,
                            BilingualRtlFormatting.isolateCode(decoded.itemCode),
                            BilingualRtlFormatting.isolateCode(decoded.priceMinor.toString()),
                        ),
                    )
                    decoded.itemCode
                }
                is LocalDecodedScanV1.Rejected -> {
                    scaleScanNotice = null
                    TrainingWorkspace.normalizeSearch(state.query)
                }
            }
            val product = sandboxState.products.firstOrNull { it.barcode == lookupBarcode }
            val added = product != null && training.add(product.id)
            if (added) onAnchorInteracted?.invoke(TrainingAnchorIds.CASHIER_SEARCH)
            change { it.copy(query = if (added) "" else it.query, notice = !added, quantityLimit = !added && product != null) }
        }
    }
    val queryChanged: (String) -> Unit = { input ->
        consumedQuery = null
        scaleScanNotice = null
        actionFeedback = null
        change { it.copy(query = input.take(80), notice = false, quantityLimit = false) }
    }
    val categoryChanged: (TrainingCategory?) -> Unit = { category -> change { it.copy(category = category) } }
    val add: (TrainingProduct) -> Unit = { product ->
        val added = training.add(product.id)
        if (added) onAnchorInteracted?.invoke(TrainingAnchorIds.CASHIER_GRID)
        actionFeedback = null
        change { it.copy(notice = !added, quantityLimit = !added) }
    }
    val holdCurrent: () -> Unit = {
        val parked = sandbox.holdBasket(basket)
        if (parked != null) {
            training.clear()
            onAnchorInteracted?.invoke(TrainingAnchorIds.CASHIER_HOLD)
            actionFeedback = posResolvedText(
                language,
                Res.string.pos_w19_trns_ticket_held_msg_en,
                Res.string.pos_w19_trns_ticket_held_msg_ar,
                language.digits(parked.number.toString()),
            )
        }
    }
    val checkoutWithTender: (TrainingTender) -> Unit = { tender ->
        val receipt = sandbox.checkout(basket, tender)
        if (receipt != null) {
            training.clear()
            onAnchorInteracted?.invoke(
                if (tender == TrainingTender.CASH) TrainingAnchorIds.CASHIER_PAY_CASH
                else TrainingAnchorIds.CASHIER_PAY_CARD,
            )
        }
    }
    val products = remember(training, sandboxState.products, state.query, state.category) {
        training.search(state.query, state.category)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val split = maxWidth.value / LocalDensity.current.fontScale >= 650
        val basketWidth = if (maxWidth < 800.dp) 300.dp else 360.dp
        val focusSearch: () -> Unit = {
            screenScope.launch {
                // The compact field can be disposed by the lazy list. scrollToItem remeasures
                // and composes it before focus is requested; wrap requestFocus safely in case detached.
                try {
                    if (!split) catalogScroll.scrollToItem(2) // intro, heading, then search
                    searchFocus.requestFocus()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Focus target not attached during layout transition; ignore safely.
                }
            }
        }
        DisposableEffect(registerSearchShortcut, split) {
            registerSearchShortcut(focusSearch)
            onDispose { registerSearchShortcut(null) }
        }
        val screenModifier = Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown && event.key == Key.K && (event.isCtrlPressed || event.isMetaPressed)) {
                focusSearch()
                true
            } else false
        }
        if (!split) {
            // Phone / enlarged text: search, filters and items scroll together. Never squeeze a
            // weighted grid to zero below fixed chrome; the total action stays reachable.
            Column(screenModifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = catalogScroll, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item(key = "intro") {
                        TrainingSandboxIntroCard(
                            sandbox = sandbox,
                            onStartGuidedTour = { localTourController.startFullWalkthrough(readOnly = false) },
                            onOpenSimulatePairing = { pairingModalOpen = true },
                            onPickModule = { localTourController.openHub(contextArea = AppArea.CASHIER) },
                            compact = true,
                        )
                    }
                    item(key = "heading") { SectionHeading(copy(Copy.SELL_TITLE)) }
                    item(key = "search") { CatalogSearch(state.query, queryChanged, searchFocus, scan) }
                    item(key = "categories") { CategoryChoices(state.category, categoryChanged) }
                    actionFeedback?.let { msg ->
                        item(key = "action-feedback") {
                            Notice(msg, info = true, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        }
                    }
                    scaleScanNotice?.let { banner ->
                        item(key = "scale-scan-notice") {
                            Notice(banner, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        }
                    }
                    if (state.notice) item(key = "notice") { CatalogNotice(state.quantityLimit) }
                    if (products.isEmpty()) item(key = "empty") { PosEmptyState(Glyph.SEARCH, copy(Copy.NO_PRODUCTS)) }
                    items(products, key = { it.id.value }, contentType = { "product-row" }) { product -> ProductRow(product) { add(product) } }
                }
                CompactBasketSummary(
                    basket = basket,
                    parkedCount = sandboxState.parkedTickets.size,
                    onHold = holdCurrent,
                    onOpenParked = {
                        parkedSheetOpen = true
                        onAnchorInteracted?.invoke(TrainingAnchorIds.CASHIER_PARKED)
                    },
                    onPayCash = { checkoutWithTender(TrainingTender.CASH) },
                    review = {
                        onAnchorInteracted?.invoke(TrainingAnchorIds.CASHIER_PAY_REVIEW)
                        review()
                    },
                )
            }
        } else {
            Column(screenModifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TrainingSandboxIntroCard(
                    sandbox = sandbox,
                    onStartGuidedTour = { localTourController.startFullWalkthrough(readOnly = false) },
                    onOpenSimulatePairing = { pairingModalOpen = true },
                    onPickModule = { localTourController.openHub(contextArea = AppArea.CASHIER) },
                )
                SectionHeading(copy(Copy.SELL_TITLE), copy(Copy.SELL_SUBTITLE))
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        CatalogSearch(state.query, queryChanged, searchFocus, scan)
                        Text(copy(Copy.SEARCH_HELP), style = MaterialTheme.typography.bodySmall, color = Muted)
                        CategoryChoices(state.category, categoryChanged)
                        actionFeedback?.let { msg ->
                            Notice(msg, info = true, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        }
                        scaleScanNotice?.let { banner ->
                            Notice(banner, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        }
                        if (state.notice) CatalogNotice(state.quantityLimit)
                        if (products.isEmpty()) {
                            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                PosEmptyState(Glyph.SEARCH, copy(Copy.NO_PRODUCTS), modifier = Modifier.widthIn(max = 420.dp))
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive((200 * LocalDensity.current.fontScale.coerceAtLeast(1f)).dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .spotlightAnchor(TrainingAnchorIds.CASHIER_GRID),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(products, key = { it.id.value }, contentType = { "product-tile" }) { product -> ProductTile(product) { add(product) } }
                            }
                        }
                    }
                    BasketPanel(
                        training = training,
                        basket = basket,
                        parkedCount = sandboxState.parkedTickets.size,
                        onHold = holdCurrent,
                        onOpenParked = {
                            parkedSheetOpen = true
                            onAnchorInteracted?.invoke(TrainingAnchorIds.CASHIER_PARKED)
                        },
                        onPayCash = { checkoutWithTender(TrainingTender.CASH) },
                        onPayCard = { checkoutWithTender(TrainingTender.CARD) },
                        modifier = Modifier.width(basketWidth).fillMaxHeight(),
                        review = {
                            onAnchorInteracted?.invoke(TrainingAnchorIds.CASHIER_PAY_REVIEW)
                            review()
                        },
                    )
                }
            }
        }
    }

    if (parkedSheetOpen) {
        PosModalSheet(
            visible = true,
            onDismissRequest = { parkedSheetOpen = false },
            title = posText(Res.string.pos_w19_trns_parked_sheet_title_en, Res.string.pos_w19_trns_parked_sheet_title_ar),
            maxDialogWidth = 520.dp,
        ) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (sandboxState.parkedTickets.isEmpty()) {
                    PosEmptyState(
                        glyph = Glyph.ORDER,
                        title = posText(Res.string.pos_w19_trns_parked_empty_en, Res.string.pos_w19_trns_parked_empty_ar),
                    )
                } else {
                    sandboxState.parkedTickets.forEach { ticket ->
                        PosCard(padding = PaddingValues(14.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "#${language.digits(ticket.number.toString())} · ${basketItemCount(ticket.itemCount)}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                )
                                Text(
                                    text = language.money(ticket.total),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Forest,
                                )
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PosPrimaryButton(
                                    text = posText(Res.string.pos_w19_trns_resume_ticket_btn_en, Res.string.pos_w19_trns_resume_ticket_btn_ar),
                                    onClick = {
                                        val resumed = sandbox.takeParkedTicket(ticket.id)
                                        if (resumed != null) {
                                            training.restoreLines(resumed.lines)
                                        }
                                        parkedSheetOpen = false
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                PosSecondaryButton(
                                    text = posText(Res.string.pos_w19_trns_discard_ticket_btn_en, Res.string.pos_w19_trns_discard_ticket_btn_ar),
                                    onClick = { sandbox.discardParkedTicket(ticket.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    sandboxState.lastReceipt?.let { receipt ->
        SimulatedReceiptSheet(
            receipt = receipt,
            onDismiss = { sandbox.clearLastReceipt() },
        )
    }

    TrainingSandboxGuidanceHost(
        sandbox = sandbox,
        currentArea = AppArea.CASHIER,
        pairingModalOpen = pairingModalOpen,
        onPairingModalOpenChange = { pairingModalOpen = it },
        tourController = localTourController,
        onResetBasket = training::clear,
    )
}

@Composable
private fun CatalogSearch(query: String, change: (String) -> Unit, searchFocus: FocusRequester, scan: () -> Unit) {
    var enterHeld by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = query,
        onValueChange = change,
        label = { Text(copy(Copy.SEARCH)) },
        leadingIcon = { PosIcon(Glyph.SEARCH, tint = Muted) },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = SurfaceWhite,
            unfocusedContainerColor = SurfaceWhite,
            disabledContainerColor = SurfaceSubtle,
            focusedBorderColor = PrimaryEmerald,
            unfocusedBorderColor = Outline,
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { scan() }),
        modifier = Modifier
            .fillMaxWidth()
            .spotlightAnchor(TrainingAnchorIds.CASHIER_SEARCH)
            .focusRequester(searchFocus)
            .onPreviewKeyEvent { event ->
            if (event.key != Key.Enter && event.key != Key.NumPadEnter) false
            else {
                if (event.type == KeyEventType.KeyUp) enterHeld = false
                else if (!enterHeld) { enterHeld = true; scan() }
                true
            }
        },
    )
}

@Composable
private fun CategoryChoices(selected: TrainingCategory?, change: (TrainingCategory?) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            PosChip(
                selected = selected == null,
                onClick = { change(null) },
                label = copy(Copy.ALL_PRODUCTS),
            )
        }
        items(TrainingCategory.entries, key = { it.name }, contentType = { "category-chip" }) { category ->
            PosChip(
                selected = selected == category,
                onClick = { change(category) },
                label = categoryTitle(category),
            )
        }
    }
}

@Composable
private fun CatalogNotice(quantityLimit: Boolean) {
    val problem = if (quantityLimit)
        PosProblem(code = "POS-CSH-002", screen = "training.register", severity = ProblemSeverity.ERROR, message = copy(Copy.STOCK_LIMIT))
    else PosProblem(code = "POS-CSH-003", screen = "training.register", severity = ProblemSeverity.ERROR, message = copy(Copy.UNKNOWN_BARCODE))
    PosProblemTelemetry(problem)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = ErrorSurface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, ErrorBorder),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            PosIcon(Glyph.WARNING, tint = ErrorText, modifier = Modifier.padding(top = 1.dp).size(18.dp))
            Column(Modifier.weight(1f)) {
                // The message alone is the live region, so a repeated scan is announced as one sentence.
                Text(
                    problem.message,
                    color = ErrorText,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodySmall,
                )
                Text("[${problem.code}]", color = ErrorText, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun CompactBasketSummary(
    basket: TrainingBasket,
    parkedCount: Int,
    onHold: () -> Unit,
    onOpenParked: () -> Unit,
    onPayCash: () -> Unit,
    review: () -> Unit,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val fontScale = LocalDensity.current.fontScale
    val countLabel = basketItemCount(basket.count)
    val hasItems = basket.lines.isNotEmpty()
    Surface(
        modifier = Modifier.spotlightAnchor(TrainingAnchorIds.CASHIER_TICKET),
        color = if (hasItems) tokens.brand.action else SurfaceWhite,
        shape = RoundedCornerShape(16.dp),
        border = if (hasItems) null else BorderStroke(1.dp, Outline),
        shadowElevation = if (hasItems) 4.dp else 1.dp,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    language.money(basket.total),
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = if (hasItems) tokens.brand.actionOn else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    countLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (hasItems) Mint else Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (fontScale < 1.5f && (hasItems || parkedCount > 0)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosSecondaryButton(
                        text = posText(Res.string.pos_w17_trn_sandbox_cashier_hold_btn_en, Res.string.pos_w17_trn_sandbox_cashier_hold_btn_ar),
                        onClick = onHold,
                        enabled = hasItems,
                        modifier = Modifier.weight(1f).spotlightAnchor(TrainingAnchorIds.CASHIER_HOLD),
                    )
                    PosSecondaryButton(
                        text = if (parkedCount > 0) {
                            posText(
                                Res.string.pos_w19_trns_parked_count_en,
                                Res.string.pos_w19_trns_parked_count_ar,
                                language.digits(parkedCount.toString()),
                            )
                        } else {
                            posText(Res.string.pos_w17_trn_sandbox_cashier_parked_btn_en, Res.string.pos_w17_trn_sandbox_cashier_parked_btn_ar)
                        },
                        onClick = onOpenParked,
                        modifier = Modifier.weight(1f).spotlightAnchor(TrainingAnchorIds.CASHIER_PARKED),
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onPayCash,
                    enabled = hasItems,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PrimaryEmerald,
                        contentColor = tokens.brand.actionOn,
                        disabledContainerColor = DisabledSurface,
                        disabledContentColor = DisabledText,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .touchTarget()
                        .spotlightAnchor(TrainingAnchorIds.CASHIER_PAY_CASH)
                        .semantics { contentDescription = countLabel },
                ) {
                    Text(
                        posText(Res.string.pos_w17_trn_sandbox_cashier_cash_btn_en, Res.string.pos_w17_trn_sandbox_cashier_cash_btn_ar),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                PosSecondaryButton(
                    text = copy(Copy.REVIEW_QUOTE),
                    onClick = review,
                    enabled = hasItems,
                    modifier = Modifier
                        .weight(1f)
                        .spotlightAnchor(TrainingAnchorIds.CASHIER_PAY_REVIEW),
                )
            }
        }
    }
}

@Composable
private fun trainingCategoryPalette(category: TrainingCategory): Pair<Color, Color> = when (category) {
    TrainingCategory.GROCERY -> Mint to OnMint
    TrainingCategory.BAKERY -> AmberSurface to AmberText
    TrainingCategory.CAFE -> Color(0xFFF3ECE4) to Color(0xFF5C4033)
    TrainingCategory.KITCHEN -> Color(0xFFCCFBF1) to Color(0xFF134E4A)
    TrainingCategory.CLOTHING -> InfoSurface to InfoText
}

@Composable
private fun ProductRow(product: TrainingProduct, add: () -> Unit) {
    val language = LocalAppLanguage.current
    val addLabel = copy(Copy.ADD_ITEM, language.text(product.name))
    val (badgeBg, badgeFg) = trainingCategoryPalette(product.category)
    Surface(
        onClick = add,
        color = SurfaceWhite,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Outline),
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth().visibleKeyboardFocus().semantics {
            role = Role.Button
            contentDescription = addLabel
        },
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(color = badgeBg, shape = RoundedCornerShape(10.dp)) {
                    PosIcon(
                        if (product.category == TrainingCategory.CLOTHING) Glyph.BAG else Glyph.BOX,
                        tint = badgeFg,
                        modifier = Modifier.padding(10.dp).size(20.dp),
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        language.text(product.name),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        language.text(product.detail),
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(color = SuccessSurface, shape = CircleShape) {
                    PosIcon(Glyph.PLUS, tint = PrimaryEmerald, modifier = Modifier.padding(8.dp).size(18.dp))
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    language.money(product.unitPrice),
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = Forest,
                )
                Surface(color = SurfaceSubtle, shape = RoundedCornerShape(999.dp)) {
                    Text(
                        copy(Copy.AVAILABLE, language.digits(product.available.toString())),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = Muted,
                    )
                }
            }
        }
    }
}

@Composable
internal fun categoryTitle(category: TrainingCategory): String = copy(when (category) {
    TrainingCategory.GROCERY -> Copy.GROCERY
    TrainingCategory.BAKERY -> Copy.BAKERY
    TrainingCategory.CAFE -> Copy.CAFE
    TrainingCategory.KITCHEN -> Copy.KITCHEN
    TrainingCategory.CLOTHING -> Copy.CLOTHING
})

@Composable
private fun ProductTile(product: TrainingProduct, add: () -> Unit) {
    val language = LocalAppLanguage.current
    val name = language.text(product.name)
    val addLabel = copy(Copy.ADD_ITEM, name)
    val (badgeBg, badgeFg) = trainingCategoryPalette(product.category)
    Surface(
        onClick = add,
        color = SurfaceWhite,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Outline),
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth().visibleKeyboardFocus().semantics {
            role = Role.Button
            contentDescription = addLabel
        },
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(color = badgeBg, shape = RoundedCornerShape(10.dp)) {
                    PosIcon(
                        if (product.category == TrainingCategory.CLOTHING) Glyph.BAG else Glyph.BOX,
                        modifier = Modifier.padding(10.dp).size(20.dp),
                        tint = badgeFg,
                    )
                }
                Surface(color = SuccessSurface, shape = CircleShape) {
                    PosIcon(Glyph.PLUS, modifier = Modifier.padding(7.dp).size(16.dp), tint = PrimaryEmerald)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    name,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    language.text(product.detail),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    language.money(product.unitPrice),
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = Forest,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Surface(color = SurfaceSubtle, shape = RoundedCornerShape(999.dp)) {
                    Text(
                        copy(Copy.AVAILABLE, language.digits(product.available.toString())),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = Muted,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BasketPanel(
    training: TrainingWorkspace,
    basket: TrainingBasket,
    parkedCount: Int,
    onHold: () -> Unit,
    onOpenParked: () -> Unit,
    onPayCash: () -> Unit,
    onPayCard: () -> Unit,
    modifier: Modifier,
    review: () -> Unit,
) {
    val language = LocalAppLanguage.current
    Surface(
        modifier = modifier.spotlightAnchor(TrainingAnchorIds.CASHIER_TICKET),
        color = SurfaceWhite,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Outline),
        shadowElevation = 2.dp,
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    copy(Copy.ORDER_BASKET),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                StatusPill(basketItemCount(basket.count))
            }
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PosSecondaryButton(
                    text = posText(Res.string.pos_w17_trn_sandbox_cashier_hold_btn_en, Res.string.pos_w17_trn_sandbox_cashier_hold_btn_ar),
                    onClick = onHold,
                    enabled = basket.lines.isNotEmpty(),
                    modifier = Modifier.spotlightAnchor(TrainingAnchorIds.CASHIER_HOLD),
                )
                PosSecondaryButton(
                    text = if (parkedCount > 0) {
                        posText(
                            Res.string.pos_w19_trns_parked_count_en,
                            Res.string.pos_w19_trns_parked_count_ar,
                            language.digits(parkedCount.toString()),
                        )
                    } else {
                        posText(Res.string.pos_w17_trn_sandbox_cashier_parked_btn_en, Res.string.pos_w17_trn_sandbox_cashier_parked_btn_ar)
                    },
                    onClick = onOpenParked,
                    modifier = Modifier.spotlightAnchor(TrainingAnchorIds.CASHIER_PARKED),
                )
                TextButton(
                    onClick = training::clear,
                    enabled = basket.lines.isNotEmpty(),
                    colors = ButtonDefaults.textButtonColors(contentColor = ErrorText),
                    modifier = Modifier.touchTarget(),
                ) { Text(copy(Copy.CLEAR_BASKET)) }
            }
            HorizontalDivider(color = Outline)
            if (basket.lines.isEmpty()) {
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Surface(color = SurfaceSubtle, shape = CircleShape) {
                        PosIcon(Glyph.BAG, modifier = Modifier.padding(12.dp).size(24.dp), tint = Muted)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(copy(Copy.EMPTY_BASKET), style = MaterialTheme.typography.titleMedium, color = TextPrimary, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(4.dp))
                    Text(copy(Copy.EMPTY_BASKET_HELP), style = MaterialTheme.typography.bodySmall, color = Muted, textAlign = TextAlign.Center)
                }
            } else {
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(basket.lines, key = { it.product.id.value }, contentType = { "basket-line" }) { line ->
                        BasketLine(line, { training.add(line.product.id) }, { training.removeOne(line.product.id) })
                    }
                }
            }
            BasketTotals(basket)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PosSuccessButton(
                    text = posText(Res.string.pos_w17_trn_sandbox_cashier_cash_btn_en, Res.string.pos_w17_trn_sandbox_cashier_cash_btn_ar),
                    onClick = onPayCash,
                    enabled = basket.lines.isNotEmpty(),
                    glyph = Glyph.WALLET,
                    modifier = Modifier.weight(1f).spotlightAnchor(TrainingAnchorIds.CASHIER_PAY_CASH),
                )
                PosSecondaryButton(
                    text = posText(Res.string.pos_w17_trn_sandbox_cashier_card_btn_en, Res.string.pos_w17_trn_sandbox_cashier_card_btn_ar),
                    onClick = onPayCard,
                    enabled = basket.lines.isNotEmpty(),
                    modifier = Modifier.weight(1f).spotlightAnchor(TrainingAnchorIds.CASHIER_PAY_CARD),
                )
            }
            PosPrimaryButton(
                text = copy(Copy.REVIEW_QUOTE),
                onClick = review,
                enabled = basket.lines.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .spotlightAnchor(TrainingAnchorIds.CASHIER_PAY_REVIEW),
            )
            Text(copy(Copy.NO_TAX_POLICY), style = MaterialTheme.typography.bodySmall, color = Muted)
        }
    }
}

@Composable
private fun SimulatedReceiptSheet(
    receipt: TrainingReceipt,
    onDismiss: () -> Unit,
) {
    val language = LocalAppLanguage.current
    val receiptNum = language.digits(receipt.receiptNumber.toString().padStart(3, '0'))
    val tenderLabel = if (receipt.tender == TrainingTender.CASH) {
        posText(Res.string.pos_w19_trns_tender_cash_en, Res.string.pos_w19_trns_tender_cash_ar)
    } else {
        posText(Res.string.pos_w19_trns_tender_card_en, Res.string.pos_w19_trns_tender_card_ar)
    }
    PosModalSheet(
        visible = true,
        onDismissRequest = onDismiss,
        title = posText(Res.string.pos_w19_trns_receipt_title_en, Res.string.pos_w19_trns_receipt_title_ar, receiptNum),
        subtitle = posText(Res.string.pos_w19_trns_receipt_sub_en, Res.string.pos_w19_trns_receipt_sub_ar),
        maxDialogWidth = 500.dp,
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StatusPill(text = tenderLabel, info = true)
            PosCard(padding = PaddingValues(16.dp)) {
                receipt.lines.forEach { line ->
                    TotalRow(
                        "${language.text(line.product.name)} × ${language.digits(line.quantity.toString())}",
                        language.money(line.total),
                    )
                }
                HorizontalDivider(color = Outline)
                TotalRow(copy(Copy.TOTAL), language.money(receipt.total), prominent = true)
            }
            PosPrimaryButton(
                text = posText(Res.string.pos_w19_trns_receipt_new_sale_btn_en, Res.string.pos_w19_trns_receipt_new_sale_btn_ar),
                onClick = onDismiss,
                glyph = Glyph.CHECK_CIRCLE,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun BasketLine(line: TrainingLine, increase: () -> Unit, decrease: () -> Unit) {
    val language = LocalAppLanguage.current
    val name = language.text(line.product.name)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(name, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                language.money(line.total),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Medium,
                color = Forest,
            )
            IconButton(onClick = decrease, modifier = Modifier.touchTarget()) {
                PosIcon(Glyph.MINUS, copy(Copy.DECREASE_ITEM, name), tint = TextPrimary)
            }
            Text(
                language.digits(line.quantity.toString()),
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                color = TextPrimary,
            )
            IconButton(
                onClick = increase,
                enabled = line.quantity < minOf(99, line.product.available),
                modifier = Modifier.touchTarget(),
            ) {
                PosIcon(Glyph.PLUS, copy(Copy.INCREASE_ITEM, name), tint = PrimaryEmerald)
            }
        }
        HorizontalDivider(color = Outline)
    }
}

@Composable
private fun BasketTotals(basket: TrainingBasket) {
    val language = LocalAppLanguage.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TotalRow(copy(Copy.SUBTOTAL), language.money(basket.total))
        TotalRow(copy(Copy.EXAMPLE_TAX), language.money(Money(basket.total.currency, 0)))
        HorizontalDivider(color = Outline)
        TotalRow(copy(Copy.TOTAL), language.money(basket.total), prominent = true)
    }
}

@Composable
internal fun TotalRow(label: String, value: String, prominent: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = if (prominent) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            color = if (prominent) Forest else Muted,
        )
        Text(
            value,
            style = (if (prominent) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyMedium)
                .copy(fontFeatureSettings = "tnum"),
            color = if (prominent) Forest else TextPrimary,
            fontWeight = if (prominent) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

@Composable
internal fun QuoteScreen(training: TrainingWorkspace, back: () -> Unit) {
    val basket by training.basket.collectAsState()
    val sandbox = training.sandbox
    val sandboxState by sandbox.state.collectAsState()
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val pagePadding = if (maxWidth < 600.dp) 16.dp else 24.dp
        LazyColumn(
            Modifier.widthIn(max = 780.dp).fillMaxSize().padding(pagePadding),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { SectionHeading(copy(Copy.QUOTE_TITLE), copy(Copy.QUOTE_NOT_RECEIPT)) }
            item { Notice(copy(Copy.QUOTE_HELP), info = true, screen = "training.quote") }
            items(basket.lines, key = { it.product.id.value }, contentType = { "quote-line" }) { line ->
                PosCard(padding = PaddingValues(16.dp)) {
                    BasketLine(line, { training.add(line.product.id) }, { training.removeOne(line.product.id) })
                }
            }
            item {
                PosCard(padding = PaddingValues(20.dp)) {
                    BasketTotals(basket)
                    Text(copy(Copy.NO_TAX_POLICY), style = MaterialTheme.typography.bodySmall, color = Muted)
                    PosPrimaryButton(
                        text = posText(Res.string.pos_w19_trns_complete_demo_sale_btn_en, Res.string.pos_w19_trns_complete_demo_sale_btn_ar),
                        onClick = {
                            if (sandbox.checkout(basket, TrainingTender.CASH) != null) {
                                training.clear()
                            }
                        },
                        enabled = basket.lines.isNotEmpty(),
                        glyph = Glyph.CHECK_CIRCLE,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    )
                    Text(copy(Copy.NO_LIVE_PAYMENT), style = MaterialTheme.typography.bodyMedium, color = Muted)
                    PosSecondaryButton(
                        text = copy(Copy.CONTINUE_BASKET),
                        onClick = back,
                        glyph = Glyph.BACK,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                    )
                }
            }
        }
    }
    sandboxState.lastReceipt?.let { receipt ->
        SimulatedReceiptSheet(
            receipt = receipt,
            onDismiss = {
                sandbox.clearLastReceipt()
                back()
            },
        )
    }
}
