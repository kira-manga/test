package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.peripherals.LocalDecodedScanV1
import com.ukkera.pos.app.peripherals.LocalScanInputCoordinatorV1
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.training.TrainingAnchorIds
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.Money
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun skuMatchesBarcodeOrCode(sku: LocalRecord, rawTarget: String, normalizedTarget: String): Boolean {
    if (sku.status?.english.equals(rawTarget, ignoreCase = true) ||
        sku.status?.english.equals(normalizedTarget, ignoreCase = true)
    ) return true
    return sku.values.any { entry ->
        val raw = entry.value.english.trim()
        if (raw.equals(rawTarget, ignoreCase = true) || raw.equals(normalizedTarget, ignoreCase = true)) {
            true
        } else {
            val normalizedVal = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw)
            normalizedVal.split(',', ';', ' ', '\n').any { token ->
                val t = token.trim()
                t.isNotEmpty() && (t.equals(rawTarget, ignoreCase = true) || t.equals(normalizedTarget, ignoreCase = true))
            }
        }
    }
}

private data class PendingScanAutoAdd(
    val targetCode: String,
    val qtyText: String,
    val previousPage: LocalWorkflowPage?,
)

/**
 * Fast, touch-friendly live POS Register backed by [LocalCashierRegisterController] (retained by
 * [EntryViewModel]), [LocalWorkflowController], `ORDER_CREATE`, `AtomicCounterCheckout`
 * (`SALE_FINALIZE` v3), and [LocalSaleReceiptPrinter].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalCashierRegisterScreen(
    runtime: UkkeraRuntime,
    controller: LocalWorkflowController,
    registerController: LocalCashierRegisterController,
    state: LocalWorkspaceState,
    token: NavigationToken,
    onOpenAdvanced: () -> Unit,
    registerSearchShortcut: ((() -> Unit)?) -> Unit = {},
) {
    val language = LocalAppLanguage.current
    val runtimePresentation by runtime.presentation.collectAsState()
    val registerState by registerController.state.collectAsState()
    val peripheralConfig by runtime.dependencies.peripherals.config.collectAsState()
    val uiScope = rememberCoroutineScope()
    val searchFocus = remember(controller) { FocusRequester() }
    val catalogGridState = rememberLazyGridState()
    val scanCoordinator = remember { LocalScanInputCoordinatorV1(peripheralConfig) }
    LaunchedEffect(peripheralConfig) { scanCoordinator.updateConfig(peripheralConfig) }
    LaunchedEffect(registerController) { registerController.syncLeaveGuard() }

    var searchEnterHeld by remember(controller) { mutableStateOf(false) }
    var pendingWeightScan by remember(controller) { mutableStateOf<PendingScanAutoAdd?>(null) }
    var selectedCategory by remember(controller) { mutableStateOf<String?>(null) }

    val page = state.page
    val shiftClosing = remember(page) {
        page?.records?.any {
            it.reference.kind == LocalRecordKind.CASH_SESSION &&
                it.status?.english.equals("CLOSING", ignoreCase = true)
        } == true
    }
    val skus = remember(page) {
        page?.records?.filter { it.reference.kind == LocalRecordKind.SKU && it.selectable }.orEmpty()
    }
    val foodWorkflowEnabled = remember(runtimePresentation.display?.uiHints?.allowedWorkflows) {
        val allowed = runtimePresentation.display?.uiHints?.allowedWorkflows
        allowed == null || LocalWorkflow.FOOD in allowed
    }
    val categoryIndex = remember(skus, language, foodWorkflowEnabled) {
        extractRegisterCategories(skus, language, foodEnabled = foodWorkflowEnabled)
    }
    val activeCategory = selectedCategory?.takeIf { it in categoryIndex.categories }
    val filteredSkus = remember(skus, activeCategory, categoryIndex) {
        if (activeCategory == null) skus
        else skus.filter { categoryIndex.categoryBySkuId[it.reference.id] == activeCategory }
    }
    val basketCurrency = remember(registerState.cart, skus, runtimePresentation.display?.branchCurrency) {
        val catalogFallback = skus.firstOrNull { extractSkuSellingPriceValue(it) != null }
            ?.let(::extractSkuSellingPriceValue)
            ?.let(::extractCurrencyFromLocalText)
            ?: runtimePresentation.display?.branchCurrency
            ?: Currency.EGP
        deriveBasketCurrency(registerState.cart, catalogFallback)
    }
    val orderCreateForm = remember(page) {
        page?.forms?.firstOrNull { it.action == LocalAction.ORDER_CREATE }
    }
    val activityChoices = remember(orderCreateForm) {
        orderCreateForm?.fields
            ?.filterIsInstance<LocalFormField.Scalar>()
            ?.firstOrNull { it.field == LocalField.ACTIVITY }
            ?.choices
            .orEmpty()
    }
    val orderCreateActivityInitial = remember(orderCreateForm) {
        (orderCreateForm?.fields
            ?.filterIsInstance<LocalFormField.Scalar>()
            ?.firstOrNull { it.field == LocalField.ACTIVITY }
            ?.initialValue as? LocalScalarValue.Choice)?.code
    }
    val channelChoices = remember(orderCreateForm) {
        orderCreateForm?.fields
            ?.filterIsInstance<LocalFormField.Scalar>()
            ?.firstOrNull { it.field == LocalField.CHANNEL }
            ?.choices
            .orEmpty()
    }
    LaunchedEffect(activityChoices, channelChoices, orderCreateActivityInitial) {
        registerController.syncChoices(activityChoices, channelChoices, orderCreateActivityInitial)
    }

    // Automatic debounced search so cashiers never need to tap a manual Refresh button.
    var lastRegisterAutoSearch by remember(controller) { mutableStateOf(state.search) }

    // Complete deferred weighed/scanned barcode auto-add ONLY after a fresh page arrives for targetCode.
    LaunchedEffect(page, state.working, state.search, pendingWeightScan) {
        val pending = pendingWeightScan ?: return@LaunchedEffect
        if (state.working) return@LaunchedEffect
        if (page == null || page === pending.previousPage) return@LaunchedEffect
        if (!state.search.trim().equals(pending.targetCode, ignoreCase = true)) {
            pendingWeightScan = null
            return@LaunchedEffect
        }
        val normalizedTarget = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(pending.targetCode)
        val matched = skus.firstOrNull { sku ->
            skuMatchesBarcodeOrCode(sku, pending.targetCode, normalizedTarget)
        } ?: skus.singleOrNull()
        if (matched != null) {
            registerController.addSkuToCart(matched, explicitQty = pending.qtyText)
            pendingWeightScan = null
            lastRegisterAutoSearch = ""
            controller.changeSearch("", token)
            controller.refresh(token)
        } else if (skus.size >= 2) {
            // Multiple matching products are shown in the catalog grid; do not display a bogus
            // "Barcode not found" error for a multi-result keyword search.
            pendingWeightScan = null
        } else {
            pendingWeightScan = null
            registerController.setScanBanner(
                posResolvedText(
                    language,
                    Res.string.pos_register_barcode_not_found_en,
                    Res.string.pos_register_barcode_not_found_ar,
                    pending.targetCode,
                    BilingualRtlFormatting.isolateCode(pending.targetCode),
                ) to true,
            )
        }
    }

    val submitScanOrSearch: () -> Unit = {
        val raw = state.search.trim()
        if (raw.isEmpty()) {
            registerController.setScanBanner(null)
            pendingWeightScan = null
            lastRegisterAutoSearch = state.search
            controller.refresh(token)
        } else if (peripheralConfig.scannerEnabled) {
            scanCoordinator.updateConfig(peripheralConfig)
            val looksLikeScaleOrFramed =
                (peripheralConfig.scannerPrefix.isNotEmpty() && raw.startsWith(peripheralConfig.scannerPrefix)) ||
                    (peripheralConfig.scannerSuffix.isNotEmpty() && raw.endsWith(peripheralConfig.scannerSuffix)) ||
                    (raw.length == 13 && raw.all { it in '0'..'9' || it in '\u0660'..'\u0669' || it in '\u06F0'..'\u06F9' })
            if (looksLikeScaleOrFramed) {
                when (val decoded = scanCoordinator.decodeSubmittedInput(raw)) {
                    is LocalDecodedScanV1.StandardBarcode -> {
                        val barcode = decoded.barcode.original
                        val normalizedBarcode = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(barcode)
                        registerController.setScanBanner(null)
                        val localMatch = skus.firstOrNull { skuMatchesBarcodeOrCode(it, barcode, normalizedBarcode) }
                        if (localMatch != null) {
                            registerController.addSkuToCart(localMatch)
                            controller.changeSearch("", token)
                        } else {
                            pendingWeightScan = PendingScanAutoAdd(barcode, "1", page)
                            lastRegisterAutoSearch = barcode
                            controller.changeSearch(barcode, token)
                            controller.refresh(token)
                        }
                    }
                    is LocalDecodedScanV1.ScaleEmbeddedWeight -> {
                        val kgText = formatMicroKg(decoded.weightKg.scaled)
                        registerController.setScanBanner(
                            posResolvedText(
                                language,
                                Res.string.pos_register_scale_weight_decoded_plu_kg_en,
                                Res.string.pos_register_scale_weight_decoded_plu_kg_ar,
                                decoded.itemCode,
                                kgText,
                                BilingualRtlFormatting.isolateCode(decoded.itemCode),
                                formatWeightKgLabel(kgText, language),
                            ) to false,
                        )
                        val normalizedPlu = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(decoded.itemCode)
                        val localMatch = skus.firstOrNull { skuMatchesBarcodeOrCode(it, decoded.itemCode, normalizedPlu) }
                        if (localMatch != null) {
                            registerController.addSkuToCart(localMatch, explicitQty = kgText)
                            controller.changeSearch("", token)
                        } else {
                            pendingWeightScan = PendingScanAutoAdd(decoded.itemCode, kgText, page)
                            lastRegisterAutoSearch = decoded.itemCode
                            controller.changeSearch(decoded.itemCode, token)
                            controller.refresh(token)
                        }
                    }
                    is LocalDecodedScanV1.ScaleEmbeddedPrice -> {
                        val priceText = formatMoneyGrouped(Money(basketCurrency, decoded.priceMinor), language)
                        pendingWeightScan = null
                        registerController.setScanBanner(
                            posResolvedText(
                                language,
                                Res.string.pos_register_scale_price_label_decoded_plu_tap_th_en,
                                Res.string.pos_register_scale_price_label_decoded_plu_tap_th_ar,
                                decoded.itemCode,
                                priceText,
                                BilingualRtlFormatting.isolateCode(decoded.itemCode),
                            ) to true,
                        )
                        lastRegisterAutoSearch = decoded.itemCode
                        controller.changeSearch(decoded.itemCode, token)
                        controller.refresh(token)
                    }
                    is LocalDecodedScanV1.Rejected -> {
                        lastRegisterAutoSearch = state.search
                        registerController.setScanBanner(
                            posResolvedText(
                                language,
                                Res.string.pos_register_barcode_rejected_en,
                                Res.string.pos_register_barcode_rejected_ar,
                                decoded.code,
                                decoded.detail,
                                BilingualRtlFormatting.isolateCode(decoded.code),
                            ) to true,
                        )
                    }
                }
            } else {
                registerController.setScanBanner(null)
                val normalizedRaw = LocalScanInputCoordinatorV1.normalizeArabicIndicDigits(raw)
                val exactLocal = skus.firstOrNull { sku ->
                    skuMatchesBarcodeOrCode(sku, raw, normalizedRaw)
                }
                if (exactLocal != null) {
                    registerController.addSkuToCart(exactLocal)
                    controller.changeSearch("", token)
                } else {
                    pendingWeightScan = PendingScanAutoAdd(raw, "1", page)
                    lastRegisterAutoSearch = raw
                    controller.refresh(token)
                }
            }
        } else {
            registerController.setScanBanner(null)
            lastRegisterAutoSearch = state.search
            controller.refresh(token)
        }
    }

    val focusSearch: () -> Unit = {
        uiScope.launch {
            try {
                catalogGridState.scrollToItem(0)
                searchFocus.requestFocus()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
            }
        }
    }
    val currentFocusSearch by rememberUpdatedState(focusSearch)
    DisposableEffect(registerSearchShortcut) {
        registerSearchShortcut { currentFocusSearch() }
        onDispose { registerSearchShortcut(null) }
    }

    val phase = registerState.phase
    val cart = registerState.cart
    val mutationInFlight = registerState.mutationInFlight

    LaunchedEffect(state.search, phase, state.working, mutationInFlight) {
        if (phase !is RegisterPhase.Building) return@LaunchedEffect
        if (state.search == lastRegisterAutoSearch) return@LaunchedEffect
        if (state.working || mutationInFlight || pendingWeightScan != null) return@LaunchedEffect
        delay(300)
        if (!state.working && !mutationInFlight && pendingWeightScan == null) {
            lastRegisterAutoSearch = state.search
            controller.refresh(token)
        }
    }

    val cartQtyBySkuId = remember(cart) { aggregateCartQtyBySkuId(cart) }
    val payCash: () -> Unit = {
        if (!shiftClosing) {
            registerController.startQuoteAndPay(
                token = token,
                orderCreateForm = orderCreateForm,
                activityChoices = activityChoices,
                channelChoices = channelChoices,
                workflowRecoveryRequired = state.recoveryRequired,
                workflowWorking = state.working,
                initialMethod = "CASH",
            )
        }
    }
    val payCard: () -> Unit = {
        if (!shiftClosing) {
            registerController.startQuoteAndPay(
                token = token,
                orderCreateForm = orderCreateForm,
                activityChoices = activityChoices,
                channelChoices = channelChoices,
                workflowRecoveryRequired = state.recoveryRequired,
                workflowWorking = state.working,
                initialMethod = "EXTERNAL",
            )
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.K && (event.isCtrlPressed || event.isMetaPressed)) {
                    focusSearch()
                    true
                } else false
            },
    ) {
        val availableWidth = maxWidth
        val fontScale = LocalDensity.current.fontScale
        val effectiveWidthDp = availableWidth.value / fontScale.coerceAtLeast(1f)
        val split = effectiveWidthDp >= 650f
        val wideHeader = cashierRegisterUsesWideHeader(availableWidth.value, fontScale)
        val busy = state.working || phase is RegisterPhase.Quoting || phase is RegisterPhase.Committing

        WorkspaceBackHandler(runtime, enabled = !split && registerState.compactTicketOpen) {
            registerController.setCompactTicketOpen(false)
        }

        val onboardingActive = LocalOwnerOnboardingActive.current
        var awaitingPostOnboardingSettle by remember(controller) { mutableStateOf(onboardingActive) }
        var onboardingRefreshDispatched by remember(controller) { mutableStateOf(false) }
        LaunchedEffect(onboardingActive, state.working, state.pendingLoaded) {
            if (onboardingActive) {
                awaitingPostOnboardingSettle = true
                onboardingRefreshDispatched = false
            } else if (awaitingPostOnboardingSettle) {
                if (!onboardingRefreshDispatched) {
                    onboardingRefreshDispatched = true
                    if (!state.working) {
                        controller.refresh(token)
                    }
                }
                if (!controller.state.value.working && state.pendingLoaded) {
                    awaitingPostOnboardingSettle = false
                }
            }
        }

        val suppressPendingDuringOnboardingOrLoad = onboardingActive ||
            awaitingPostOnboardingSettle ||
            !state.pendingLoaded ||
            state.working
        val hasActionablePending = !suppressPendingDuringOnboardingOrLoad &&
            (state.pending.isNotEmpty() || state.pendingProblem != null)
        val showPendingBanner = !suppressPendingDuringOnboardingOrLoad &&
            (hasActionablePending || (state.recoveryRequired && state.page != null))

        Column(
            Modifier.fillMaxSize().padding(if (split && availableWidth >= 800.dp) 20.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CashierRegisterHeader(
                wideHeader = wideHeader,
                busy = busy,
                onRefresh = { controller.refresh(token) },
                onOpenAdvanced = { registerController.openAdvancedWithRecovery(token, null, onOpenAdvanced) },
                saleCompleted = phase is RegisterPhase.Completed,
                hasPendingRecovery = hasActionablePending,
                readProblem = state.readProblem,
                sessionProblem = runtimePresentation.sessionProblem,
                parkedCount = registerState.parkedTickets.size,
                onOpenParked = { registerController.setParkedDrawerOpen(true) },
                onResolvePending = { runtime.openPendingDrawer() },
            )

            PosFixedProgressSlot(visible = busy)

            // Pending recovery alert banner (suppress routine-check banner/telemetry during initial sign-in loading)
            if (showPendingBanner) {
                val routineCheckOnly = !hasActionablePending
                val bannerCode = when {
                    state.pending.isNotEmpty() -> PosUiNoticeCodes.CSH_PENDING_BANNER
                    state.pendingProblem != null -> PosUiNoticeCodes.codeFor(state.pendingProblem)
                    else -> null
                }
                LaunchedEffect(bannerCode, state.pending.size, state.pendingProblem, routineCheckOnly) {
                    if (!routineCheckOnly && bannerCode != null) {
                        PosNoticeTelemetry.onNoticeDisplayed?.invoke(
                            bannerCode,
                            "WARN",
                            "cashier.register",
                            "",
                        )
                    }
                }
                val tokens = LocalUkkeraTokens.current
                val bannerBg = if (routineCheckOnly) tokens.status.info.surface else AmberSurface
                val bannerBorder = if (routineCheckOnly) tokens.status.info.border else AmberBorder
                val bannerFg = if (routineCheckOnly) tokens.status.info.text else AmberText
                Surface(shape = RoundedCornerShape(14.dp), color = bannerBg, border = BorderStroke(1.dp, bannerBorder)) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PosIcon(if (routineCheckOnly) Glyph.INFO else Glyph.WARNING, tint = bannerFg)
                        val bannerText = when {
                            state.pending.isNotEmpty() -> PosUiNoticeCodes.format(
                                posText(
                                    Res.string.pos_register_pending_or_unresolved_operation_reta_en,
                                    Res.string.pos_register_pending_or_unresolved_operation_reta_ar,
                                    state.pending.size,
                                    language.digits(state.pending.size.toString()),
                                ),
                                PosUiNoticeCodes.CSH_PENDING_BANNER,
                            )
                            state.pendingProblem != null -> localProblem(state.pendingProblem)
                            else -> posText(
                                Res.string.pos_register_checking_saved_operations_before_sta_en,
                                Res.string.pos_register_checking_saved_operations_before_sta_ar,
                            )
                        }
                        Text(
                            bannerText,
                            color = bannerFg,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        if (!routineCheckOnly) {
                            val tokens = LocalUkkeraTokens.current
                            Button(
                                onClick = { runtime.openPendingDrawer() },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = tokens.brand.action,
                                    contentColor = tokens.brand.actionOn,
                                ),
                                modifier = Modifier.touchTarget(),
                            ) {
                                Text(posText(Res.string.pos_register_resolve_now_en, Res.string.pos_register_resolve_now_ar))
                            }
                        }
                    }
                }
            }

            if (shiftClosing) {
                val closingMsg = posText(
                    Res.string.pos_w17_reg_shift_closing_banner_en,
                    Res.string.pos_w17_reg_shift_closing_banner_ar,
                )
                PosProblemTelemetry(
                    PosProblem(
                        code = "POS-REG-041",
                        screen = "cashier.register.screen",
                        severity = ProblemSeverity.WARNING,
                        message = closingMsg,
                    ),
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AmberSurface,
                    border = BorderStroke(1.dp, AmberBorder),
                    modifier = Modifier.fillMaxWidth().testTag("register-shift-closing-banner"),
                ) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f, fill = false),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PosIcon(Glyph.WARNING, tint = AmberText)
                            Text(
                                text = closingMsg,
                                color = AmberText,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        PosPrimaryButton(
                            text = posText(
                                Res.string.pos_w17_reg_go_to_drawer_en,
                                Res.string.pos_w17_reg_go_to_drawer_ar,
                            ),
                            glyph = Glyph.WALLET,
                            onClick = {
                                if (!runtime.navigator.isCurrent(token)) return@PosPrimaryButton
                                registerController.clearLeaveGuardForNavigation()
                                runtime.selectPrimaryArea(AppArea.DRAWER, runtime.navigator.token())
                            },
                            modifier = Modifier.testTag("register-go-to-drawer-cta"),
                        )
                    }
                }
            }

            // Only show top readProblem notice if products are still displayed or another phase is active;
            // when the catalog grid itself is empty on Building, the service-status PosEmptyState renders it cleanly without contradiction.
            if (state.readProblem != null && (skus.isNotEmpty() || phase !is RegisterPhase.Building)) {
                Notice(localReadProblem(state.readProblem, runtimePresentation.remoteMasterClient), caution = true, code = "POS-REG-003", screen = "cashier.register.screen")
            }
            registerState.errorBanner?.let { err ->
                RegisterErrorNotice(err, language)
            }
            registerState.scanBanner?.let { (msg, caution) ->
                Notice(
                    msg,
                    caution = caution,
                    info = !caution,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, code = "POS-REG-001", screen = "cashier.register.screen")
            }

            // Completed receipt card or cash-session prompt or main register
            when (val currentPhase = phase) {
                is RegisterPhase.Completed -> {
                    RegisterCompletedReceiptCard(
                        completed = currentPhase,
                        onReprint = { registerController.reprintCompletedReceipt(currentPhase) },
                        onNewSale = { registerController.startNewSale(token) },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                }
                is RegisterPhase.NeedsCashSession -> {
                    val readiness = currentPhase.readiness
                    val canConfigureSetup = when (readiness) {
                        is CashShiftReadiness.NeedsDrawerSetup -> readiness.canConfigure
                        is CashShiftReadiness.NeedsCustodianSetup -> readiness.canConfigure
                        is CashShiftReadiness.AllDrawersInUse -> readiness.canConfigure
                        else -> false
                    }
                    val waitingForManager = (readiness is CashShiftReadiness.AllDrawersInUse ||
                        readiness is CashShiftReadiness.NeedsDrawerSetup ||
                        readiness is CashShiftReadiness.NeedsCustodianSetup) && !canConfigureSetup
                    val defaultDrawerName = posText(
                        Res.string.pos_w16_drawer_default_label_en,
                        Res.string.pos_w16_drawer_default_label_ar,
                    )
                    PosCard(modifier = Modifier.testTag("register-needs-cash-session-card")) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(color = AmberSurface, shape = CircleShape) {
                                PosIcon(Glyph.WALLET, tint = AmberText, modifier = Modifier.padding(12.dp).size(24.dp))
                            }
                            CardHeading(
                                if (readiness is CashShiftReadiness.AllDrawersInUse) {
                                    posText(Res.string.pos_w18_cash_all_drawers_title_en, Res.string.pos_w18_cash_all_drawers_title_ar)
                                } else {
                                    posText(Res.string.pos_register_open_cash_drawer_required_en, Res.string.pos_register_open_cash_drawer_required_ar)
                                },
                                posText(
                                    Res.string.pos_register_your_order_was_quoted_but_you_need_a_en,
                                    Res.string.pos_register_your_order_was_quoted_but_you_need_a_ar,
                                    formatAmountForLocale(currentPhase.payableText, language),
                                ),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        when (readiness) {
                            is CashShiftReadiness.ReadyToOpen -> {
                                if (readiness.drawers.size > 1) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        readiness.drawers.forEach { choice ->
                                            val drawerLabel = sanitizeDisplayTitle(language.text(choice.label), defaultDrawerName)
                                            PosChip(
                                                selected = choice.reference.id == (currentPhase.selectedDrawerId ?: readiness.defaultDrawer.reference.id),
                                                enabled = !currentPhase.busy,
                                                onClick = { registerController.selectQuickShiftDrawer(choice.reference.id) },
                                                label = drawerLabel,
                                            )
                                        }
                                    }
                                } else {
                                    val drawerLabel = sanitizeDisplayTitle(language.text(readiness.defaultDrawer.label), defaultDrawerName)
                                    Text(
                                        "${posText(Res.string.pos_w15_reg_drawer_label_en, Res.string.pos_w15_reg_drawer_label_ar)}: $drawerLabel",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextPrimary,
                                    )
                                }
                                OutlinedTextField(
                                    value = currentPhase.openingFloatInput,
                                    onValueChange = registerController::updateQuickShiftOpeningFloat,
                                    singleLine = true,
                                    enabled = !currentPhase.busy,
                                    shape = RoundedCornerShape(12.dp),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    label = {
                                        Text(
                                            posText(
                                                Res.string.pos_w15_reg_opening_float_label_en,
                                                Res.string.pos_w15_reg_opening_float_label_ar,
                                                language.currencyLabel(currentPhase.currency),
                                            ),
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth().testTag("register-quick-shift-float-input"),
                                )
                            }
                            is CashShiftReadiness.AllDrawersInUse -> {
                                if (readiness.canConfigure) {
                                    Text(
                                        posText(
                                            Res.string.pos_w18_cash_all_drawers_manager_sub_en,
                                            Res.string.pos_w18_cash_all_drawers_manager_sub_ar,
                                            readiness.suggestedDrawerLabel,
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextPrimary,
                                    )
                                    OutlinedTextField(
                                        value = currentPhase.openingFloatInput,
                                        onValueChange = registerController::updateQuickShiftOpeningFloat,
                                        singleLine = true,
                                        enabled = !currentPhase.busy,
                                        shape = RoundedCornerShape(12.dp),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        label = {
                                            Text(
                                                posText(
                                                    Res.string.pos_w15_reg_opening_float_label_en,
                                                    Res.string.pos_w15_reg_opening_float_label_ar,
                                                    language.currencyLabel(currentPhase.currency),
                                                ),
                                            )
                                        },
                                        modifier = Modifier.fillMaxWidth().testTag("register-quick-shift-float-input"),
                                    )
                                } else {
                                    Notice(
                                        posText(
                                            Res.string.pos_w18_cash_all_drawers_cashier_sub_en,
                                            Res.string.pos_w18_cash_all_drawers_cashier_sub_ar,
                                        ),
                                        info = true,
                                    )
                                }
                            }
                            is CashShiftReadiness.NeedsDrawerSetup,
                            is CashShiftReadiness.NeedsCustodianSetup,
                            -> {
                                if (canConfigureSetup) {
                                    Text(
                                        posText(
                                            Res.string.pos_w15_reg_admin_setup_drawer_hint_en,
                                            Res.string.pos_w15_reg_admin_setup_drawer_hint_ar,
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextPrimary,
                                    )
                                    OutlinedTextField(
                                        value = currentPhase.openingFloatInput,
                                        onValueChange = registerController::updateQuickShiftOpeningFloat,
                                        singleLine = true,
                                        enabled = !currentPhase.busy,
                                        shape = RoundedCornerShape(12.dp),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        label = {
                                            Text(
                                                posText(
                                                    Res.string.pos_w15_reg_opening_float_label_en,
                                                    Res.string.pos_w15_reg_opening_float_label_ar,
                                                    language.currencyLabel(currentPhase.currency),
                                                ),
                                            )
                                        },
                                        modifier = Modifier.fillMaxWidth().testTag("register-quick-shift-float-input"),
                                    )
                                } else {
                                    Notice(
                                        if (readiness is CashShiftReadiness.NeedsDrawerSetup) {
                                            posText(
                                                Res.string.pos_w18_cash_needs_drawer_sub_en,
                                                Res.string.pos_w18_cash_needs_drawer_sub_ar,
                                            )
                                        } else {
                                            posText(
                                                Res.string.pos_w18_cash_needs_activation_sub_en,
                                                Res.string.pos_w18_cash_needs_activation_sub_ar,
                                            )
                                        },
                                        info = true,
                                    )
                                }
                            }
                            else -> Unit
                        }
                        currentPhase.inlineError?.let { err ->
                            Notice(
                                language.text(err),
                                caution = true,
                                code = "POS-REG-039",
                                screen = "cashier.register.screen",
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            when {
                                readiness is CashShiftReadiness.ReadyToOpen -> {
                                    PosPrimaryButton(
                                        text = posText(
                                            Res.string.pos_w15_reg_open_shift_continue_cta_en,
                                            Res.string.pos_w15_reg_open_shift_continue_cta_ar,
                                        ),
                                        onClick = { registerController.openShiftAndContinueToPayment(token) },
                                        enabled = !currentPhase.busy,
                                        glyph = Glyph.WALLET,
                                        modifier = Modifier.testTag("register-quick-open-shift-cta"),
                                    )
                                }
                                readiness is CashShiftReadiness.AllDrawersInUse && readiness.canConfigure -> {
                                    PosPrimaryButton(
                                        text = posText(
                                            Res.string.pos_w18_cash_all_drawers_manager_cta_en,
                                            Res.string.pos_w18_cash_all_drawers_manager_cta_ar,
                                        ),
                                        onClick = { registerController.openShiftAndContinueToPayment(token) },
                                        enabled = !currentPhase.busy,
                                        glyph = Glyph.WALLET,
                                        modifier = Modifier.testTag("register-quick-add-drawer-open-shift-cta"),
                                    )
                                }
                                canConfigureSetup -> {
                                    PosPrimaryButton(
                                        text = posText(
                                            Res.string.pos_w15_reg_setup_drawer_open_shift_cta_en,
                                            Res.string.pos_w15_reg_setup_drawer_open_shift_cta_ar,
                                        ),
                                        onClick = { registerController.openShiftAndContinueToPayment(token) },
                                        enabled = !currentPhase.busy,
                                        glyph = Glyph.WALLET,
                                        modifier = Modifier.testTag("register-quick-setup-open-shift-cta"),
                                    )
                                }
                                waitingForManager -> {
                                    PosPrimaryButton(
                                        text = posText(
                                            Res.string.pos_w18_cash_refresh_cta_en,
                                            Res.string.pos_w18_cash_refresh_cta_ar,
                                        ),
                                        onClick = { registerController.refreshCashShiftReadiness(token) },
                                        enabled = !currentPhase.busy,
                                        glyph = Glyph.REFRESH,
                                        modifier = Modifier.testTag("register-quick-shift-refresh-cta"),
                                    )
                                }
                                readiness is CashShiftReadiness.Unavailable -> {
                                    PosPrimaryButton(
                                        text = posText(Res.string.pos_register_open_cash_drawer_en, Res.string.pos_register_open_cash_drawer_ar),
                                        onClick = {
                                            if (!runtime.navigator.isCurrent(token)) return@PosPrimaryButton
                                            registerController.returnToBuilding()
                                            registerController.clearLeaveGuardForNavigation()
                                            runtime.navigate(NavigationAction.SelectArea(AppArea.DRAWER), runtime.navigator.token())
                                        },
                                        enabled = !currentPhase.busy,
                                        glyph = Glyph.WALLET,
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    if (!runtime.navigator.isCurrent(token)) return@OutlinedButton
                                    registerController.returnToBuilding()
                                    registerController.clearLeaveGuardForNavigation()
                                    controller.selectRecord(LocalRecordReference(LocalRecordKind.ORDER, currentPhase.orderId), runtime.navigator.token())
                                    onOpenAdvanced()
                                },
                                enabled = !currentPhase.busy,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget(),
                            ) { Text(posText(Res.string.pos_register_open_order_in_multi_stage_view_en, Res.string.pos_register_open_order_in_multi_stage_view_ar)) }
                            OutlinedButton(
                                onClick = { registerController.returnToBuilding() },
                                enabled = !currentPhase.busy,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget(),
                            ) { Text(posText(Res.string.pos_register_back_to_register_en, Res.string.pos_register_back_to_register_ar)) }
                        }
                    }
                }
                is RegisterPhase.NeedsRecovery -> {
                    val recoveryCode = when (currentPhase.action) {
                        LocalAction.ORDER_CANCEL -> PosUiNoticeCodes.CSH_CANCEL_RECOVERY
                        LocalAction.SALE_FINALIZE -> PosUiNoticeCodes.CSH_PAYMENT_RECOVERY
                        else -> PosUiNoticeCodes.CSH_ORDER_RECOVERY
                    }
                    LaunchedEffect(currentPhase.operationId, recoveryCode) {
                        PosNoticeTelemetry.onNoticeDisplayed?.invoke(
                            recoveryCode,
                            "ERROR",
                            "cashier.register.recovery",
                            "",
                        )
                    }
                    Surface(shape = RoundedCornerShape(16.dp), color = AmberSurface, border = BorderStroke(1.dp, AmberBorder)) {
                        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PosIcon(Glyph.WARNING, tint = AmberText)
                                CardHeading(
                                    posText(Res.string.pos_register_verify_operation_outcome_en, Res.string.pos_register_verify_operation_outcome_ar),
                                    modifier = Modifier.weight(1f),
                                )
                                PosInfoDetailsButton(
                                    title = posText(Res.string.pos_w18_details_support_title_en, Res.string.pos_w18_details_support_title_ar),
                                    entries = listOf(
                                        PosTechnicalDetailEntry(
                                            label = copy(Copy.OPERATION_ID),
                                            value = currentPhase.operationId.value,
                                            monospace = true,
                                        ),
                                    ),
                                    closeLabel = posText(Res.string.pos_w18_details_close_en, Res.string.pos_w18_details_close_ar),
                                    copyLabel = posText(Res.string.pos_w18_details_copy_en, Res.string.pos_w18_details_copy_ar),
                                    copiedLabel = posText(Res.string.pos_w18_details_copied_en, Res.string.pos_w18_details_copied_ar),
                                    testTag = "register-recovery-support-details",
                                )
                            }
                            Text(
                                PosUiNoticeCodes.format(language.text(currentPhase.reason), recoveryCode),
                                color = AmberText,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                PosPrimaryButton(
                                    text = posText(Res.string.pos_register_check_outcome_en, Res.string.pos_register_check_outcome_ar),
                                    onClick = { registerController.checkRecoveryOutcome(token, currentPhase, onOpenAdvanced) },
                                    enabled = !currentPhase.checking,
                                    glyph = Glyph.REFRESH,
                                )
                                OutlinedButton(
                                    onClick = { runtime.openPendingDrawer() },
                                    enabled = !currentPhase.checking,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceWhite, contentColor = TextPrimary),
                                    modifier = Modifier.touchTarget(),
                                ) {
                                    PosIcon(Glyph.PENDING, tint = PrimaryEmerald, size = 18.dp)
                                    Spacer(Modifier.width(6.dp))
                                    Text(posText(Res.string.pos_w12_b2_open_pending_actions_en, Res.string.pos_w12_b2_open_pending_actions_ar))
                                }
                                OutlinedButton(
                                    onClick = { registerController.openAdvancedWithRecovery(token, currentPhase.operationId, onOpenAdvanced) },
                                    enabled = !currentPhase.checking,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceWhite, contentColor = TextPrimary),
                                    modifier = Modifier.touchTarget(),
                                ) { Text(posText(Res.string.pos_register_open_full_recovery_view_en, Res.string.pos_register_open_full_recovery_view_ar)) }
                            }
                        }
                    }
                }
                else -> {
                    var registerPageLoaded by remember(controller, state.workflow) { mutableStateOf(false) }
                    val registerPageResolved = state.page != null || state.readProblem != null
                    if (registerPageResolved && !registerPageLoaded) {
                        SideEffect { registerPageLoaded = true }
                    }
                    val registerInitialLoading = !registerPageLoaded && !registerPageResolved
                    PosContentTransition(
                        targetState = (registerInitialLoading || initialPageLoading(state, controller)) && skus.isEmpty(),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) { loading ->
                        if (loading) {
                            PosSkeletonGrid(columns = if (effectiveWidthDp >= 1100f) 3 else if (effectiveWidthDp < 260f) 1 else 2)
                            return@PosContentTransition
                        }
                        Column(Modifier.fillMaxSize()) {
                            if (split) {
                                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                    // Left: Search & Product Grid
                                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Box(Modifier.fillMaxWidth().spotlightAnchor(TrainingAnchorIds.CASHIER_SEARCH)) {
                                            RegisterSearchField(
                                                query = state.search,
                                                enabled = !busy,
                                                focusRequester = searchFocus,
                                                onChange = { controller.changeSearch(it, token) },
                                                enterHeld = searchEnterHeld,
                                                setEnterHeld = { searchEnterHeld = it },
                                                onSubmit = submitScanOrSearch,
                                            )
                                        }
                                        if (categoryIndex.categories.size >= 2) {
                                            RegisterCategoryFilterBar(
                                                categories = categoryIndex.categories,
                                                selectedCategory = activeCategory,
                                                enabled = !busy,
                                                onSelect = { selectedCategory = it },
                                            )
                                        }
                                        if (filteredSkus.isEmpty()) {
                                            Box(
                                                Modifier
                                                    .weight(1f)
                                                    .fillMaxWidth()
                                                    .padding(top = 12.dp)
                                                    .spotlightAnchor(TrainingAnchorIds.CASHIER_GRID),
                                                contentAlignment = Alignment.TopCenter,
                                            ) {
                                                RegisterCatalogEmptyOrUnavailableState(
                                                    readProblem = state.readProblem,
                                                    searchQuery = state.search.ifBlank { activeCategory.orEmpty() },
                                                    onRefresh = { controller.refresh(token) },
                                                    onClearSearch = {
                                                        selectedCategory = null
                                                        lastRegisterAutoSearch = ""
                                                        controller.changeSearch("", token)
                                                        controller.refresh(token)
                                                    },
                                                    onOpenCatalog = { runtime.navigate(NavigationAction.SelectArea(AppArea.CATALOG), token) },
                                                    modifier = Modifier.widthIn(max = 460.dp),
                                                    remoteMasterClient = runtimePresentation.remoteMasterClient,
                                                )
                                            }
                                        } else {
                                            LazyVerticalGrid(
                                                columns = GridCells.Adaptive((168 * LocalDensity.current.fontScale.coerceAtLeast(1f)).dp),
                                                state = catalogGridState,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxWidth()
                                                    .spotlightAnchor(TrainingAnchorIds.CASHIER_GRID),
                                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            ) {
                                                items(
                                                    filteredSkus,
                                                    key = { it.reference.id.value },
                                                    contentType = { "register-sku-tile" },
                                                ) { sku ->
                                                    val inCart = cartQtyBySkuId[sku.reference.id]
                                                    RegisterProductTile(sku, inCart, enabled = !busy) { registerController.addSkuToCart(sku) }
                                                }
                                            }
                                            if (page?.nextCursor != null) {
                                                OutlinedButton(
                                                    onClick = { controller.refresh(token, nextPage = true) },
                                                    enabled = !busy,
                                                    shape = RoundedCornerShape(12.dp),
                                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceWhite),
                                                    modifier = Modifier.fillMaxWidth().touchTarget(),
                                                ) { Text(copy(Copy.NEXT_PAGE)) }
                                            }
                                        }
                                    }
                                    // Right: Live Ticket & Pay Panel
                                    RegisterTicketPanel(
                                        cart = cart,
                                        channel = registerState.selectedChannel,
                                        channels = channelChoices,
                                        busy = busy,
                                        canSell = orderCreateForm != null && !state.recoveryRequired && !shiftClosing,
                                        hasActiveDraftOrder = registerState.activeDraftOrder != null,
                                        onSelectChannel = registerController::selectChannel,
                                        onStepQty = registerController::updateItemQty,
                                        onEditQty = registerController::editItemQty,
                                        onRemove = registerController::removeItem,
                                        onClear = registerController::clearCart,
                                        onPayCash = payCash,
                                        onPayCard = payCard,
                                        modifier = Modifier
                                            .width(
                                                when {
                                                    availableWidth >= 1040.dp -> 384.dp
                                                    availableWidth >= 920.dp -> 360.dp
                                                    availableWidth >= 740.dp -> 320.dp
                                                    else -> 300.dp
                                                },
                                            )
                                            .fillMaxHeight()
                                            .spotlightAnchor(TrainingAnchorIds.CASHIER_TICKET),
                                        onHoldTicket = { registerController.holdCurrentTicket() },
                                        manualDiscountMode = registerState.manualDiscountMode,
                                        manualDiscountInput = registerState.manualDiscountInput,
                                        promoCode = registerState.promoCode,
                                        onManualDiscountModeChange = registerController::setManualDiscountMode,
                                        onManualDiscountInputChange = registerController::setManualDiscountInput,
                                        onPromoCodeChange = registerController::setPromoCode,
                                        onSerialIdChange = registerController::setItemSerialId,
                                        onConversionSelect = registerController::selectItemConversion,
                                        onAddAnotherSerialUnit = registerController::addAnotherSerializedUnit,
                                        basketCurrency = basketCurrency,
                                    )
                                }
                            } else {
                                // Compact phone layout
                                if (registerState.compactTicketOpen) {
                                    Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedButton(
                                            onClick = { registerController.setCompactTicketOpen(false) },
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceWhite, contentColor = TextPrimary),
                                            modifier = Modifier.touchTarget(),
                                        ) {
                                            PosIcon(Glyph.BACK, tint = TextPrimary, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(posText(Res.string.pos_register_back_to_items_en, Res.string.pos_register_back_to_items_ar))
                                        }
                                        RegisterTicketPanel(
                                            cart = cart,
                                            channel = registerState.selectedChannel,
                                            channels = channelChoices,
                                            busy = busy,
                                            canSell = orderCreateForm != null && !state.recoveryRequired && !shiftClosing,
                                            hasActiveDraftOrder = registerState.activeDraftOrder != null,
                                            onSelectChannel = registerController::selectChannel,
                                            onStepQty = registerController::updateItemQty,
                                            onEditQty = registerController::editItemQty,
                                            onRemove = registerController::removeItem,
                                            onClear = registerController::clearCart,
                                            onPayCash = payCash,
                                            onPayCard = payCard,
                                            modifier = Modifier.weight(1f).fillMaxWidth().spotlightAnchor(TrainingAnchorIds.CASHIER_TICKET),
                                            compactScrollable = true,
                                            onHoldTicket = { registerController.holdCurrentTicket() },
                                            manualDiscountMode = registerState.manualDiscountMode,
                                            manualDiscountInput = registerState.manualDiscountInput,
                                            promoCode = registerState.promoCode,
                                            onManualDiscountModeChange = registerController::setManualDiscountMode,
                                            onManualDiscountInputChange = registerController::setManualDiscountInput,
                                            onPromoCodeChange = registerController::setPromoCode,
                                            onSerialIdChange = registerController::setItemSerialId,
                                            onConversionSelect = registerController::selectItemConversion,
                                            onAddAnotherSerialUnit = registerController::addAnotherSerializedUnit,
                                            basketCurrency = basketCurrency,
                                        )
                                    }
                                } else {
                                    LazyVerticalGrid(
                                        columns = GridCells.Fixed(if (effectiveWidthDp < 260f) 1 else 2),
                                        state = catalogGridState,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                            .spotlightAnchor(TrainingAnchorIds.CASHIER_GRID),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        item(key = "reg-search", contentType = "search", span = { GridItemSpan(maxLineSpan) }) {
                                            Box(Modifier.fillMaxWidth().spotlightAnchor(TrainingAnchorIds.CASHIER_SEARCH)) {
                                                RegisterSearchField(
                                                    query = state.search,
                                                    enabled = !busy,
                                                    focusRequester = searchFocus,
                                                    onChange = { controller.changeSearch(it, token) },
                                                    enterHeld = searchEnterHeld,
                                                    setEnterHeld = { searchEnterHeld = it },
                                                    onSubmit = submitScanOrSearch,
                                                )
                                            }
                                        }
                                        if (categoryIndex.categories.size >= 2) {
                                            item(key = "reg-categories", contentType = "categories", span = { GridItemSpan(maxLineSpan) }) {
                                                RegisterCategoryFilterBar(
                                                    categories = categoryIndex.categories,
                                                    selectedCategory = activeCategory,
                                                    enabled = !busy,
                                                    onSelect = { selectedCategory = it },
                                                )
                                            }
                                        }
                                        if (filteredSkus.isEmpty()) {
                                            item(key = "reg-empty", contentType = "empty", span = { GridItemSpan(maxLineSpan) }) {
                                                RegisterCatalogEmptyOrUnavailableState(
                                                    readProblem = state.readProblem,
                                                    searchQuery = state.search.ifBlank { activeCategory.orEmpty() },
                                                    onRefresh = { controller.refresh(token) },
                                                    onClearSearch = {
                                                        selectedCategory = null
                                                        lastRegisterAutoSearch = ""
                                                        controller.changeSearch("", token)
                                                        controller.refresh(token)
                                                    },
                                                    onOpenCatalog = { runtime.navigate(NavigationAction.SelectArea(AppArea.CATALOG), token) },
                                                    remoteMasterClient = runtimePresentation.remoteMasterClient,
                                                )
                                            }
                                        }
                                        items(
                                            filteredSkus,
                                            key = { it.reference.id.value },
                                            contentType = { "register-sku-tile" },
                                        ) { sku ->
                                            val inCart = cartQtyBySkuId[sku.reference.id]
                                            RegisterProductTile(sku, inCart, enabled = !busy) { registerController.addSkuToCart(sku) }
                                        }
                                        if (page?.nextCursor != null) {
                                            item(key = "reg-next", contentType = "next-page", span = { GridItemSpan(maxLineSpan) }) {
                                                OutlinedButton(
                                                    onClick = { controller.refresh(token, nextPage = true) },
                                                    enabled = !busy,
                                                    shape = RoundedCornerShape(12.dp),
                                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceWhite),
                                                    modifier = Modifier.fillMaxWidth().touchTarget(),
                                                ) { Text(copy(Copy.NEXT_PAGE)) }
                                            }
                                        }
                                    }
                                    val compactItemCount = remember(cart) { registerCartUnitCount(cart) }
                                    val compactSubtotalMinor = remember(cart, basketCurrency) {
                                        computeProvisionalBasketMinor(cart, basketCurrency)
                                    }
                                    Box(Modifier.fillMaxWidth().spotlightAnchor(TrainingAnchorIds.CASHIER_PAY_REVIEW)) {
                                        CompactRegisterCheckoutBar(
                                            itemCount = compactItemCount,
                                            provisionalSubtotalMinor = compactSubtotalMinor,
                                            busy = busy || shiftClosing,
                                            onReview = { registerController.setCompactTicketOpen(true) },
                                            currency = basketCurrency,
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

    // Parked Tickets Drawer Modal
    if (registerState.parkedDrawerOpen) {
        ParkedTicketsDialog(
            parkedTickets = registerState.parkedTickets,
            busy = state.working || phase is RegisterPhase.Quoting || phase is RegisterPhase.Committing,
            onResume = registerController::resumeParkedTicket,
            onDiscard = registerController::discardParkedTicket,
            onDismiss = { registerController.setParkedDrawerOpen(false) },
            defaultCurrency = basketCurrency,
        )
    }

    // Payment Confirmation Modal
    val confirmPhase = phase as? RegisterPhase.ConfirmPayment
    if (confirmPhase != null) {
        RegisterPaymentConfirmationDialog(
            confirm = confirmPhase,
            errorBanner = registerState.errorBanner,
            onOpenAdvanced = { splitCashMinor ->
                if (!runtime.navigator.isCurrent(token)) return@RegisterPaymentConfirmationDialog
                controller.retailPhysical.suggestInitialPaymentAmount(splitCashMinor)
                registerController.returnToBuilding()
                registerController.clearLeaveGuardForNavigation()
                controller.selectRecord(LocalRecordReference(LocalRecordKind.ORDER, confirmPhase.orderId), runtime.navigator.token())
                onOpenAdvanced()
            },
            onDismiss = registerController::returnToBuilding,
            onCommit = { method, tenderedMinor, tenderId, terminal, extRef ->
                registerController.commitAtomicCheckout(
                    token = token,
                    confirm = confirmPhase,
                    methodCode = method,
                    tenderedMinor = tenderedMinor,
                    selectedTenderId = tenderId,
                    terminal = terminal,
                    externalRef = extRef,
                    language = language,
                )
            },
        )
    }
}

@Composable
internal fun RegisterErrorNotice(err: RegisterErrorBanner, language: AppLanguage) {
    val msg = language.text(err.message)
    val liveMod = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }
    when (err.reason) {
        PosRegisterErrorReason.PARKED_TICKET_LIMIT_REACHED ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-010", screen = "cashier.register.screen")
        PosRegisterErrorReason.CART_LINE_LIMIT_EXCEEDED ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-011", screen = "cashier.register.screen")
        PosRegisterErrorReason.QUANTITY_OVERFLOW ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-012", screen = "cashier.register.screen")
        PosRegisterErrorReason.SESSION_REAUTH_REQUIRED ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-013", screen = "cashier.register.screen")
        PosRegisterErrorReason.ORDER_TOTAL_UNVERIFIABLE ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-014", screen = "cashier.register.screen")
        PosRegisterErrorReason.ORDER_QUOTE_READ_UNAVAILABLE ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-015", screen = "cashier.register.screen")
        PosRegisterErrorReason.ORDER_CREATE_UNAVAILABLE ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-016", screen = "cashier.register.screen")
        PosRegisterErrorReason.INVALID_LINE_QUANTITY ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-017", screen = "cashier.register.screen")
        PosRegisterErrorReason.CATALOG_REVISION_UNAVAILABLE ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-018", screen = "cashier.register.screen")
        PosRegisterErrorReason.INVALID_DISCOUNT_FIXED ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-019", screen = "cashier.register.screen")
        PosRegisterErrorReason.INVALID_DISCOUNT_PERCENT ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-020", screen = "cashier.register.screen")
        PosRegisterErrorReason.SERIAL_ID_REQUIRED ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-021", screen = "cashier.register.screen")
        PosRegisterErrorReason.SERIAL_ID_INVALID ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-022", screen = "cashier.register.screen")
        PosRegisterErrorReason.SERIAL_ID_DUPLICATE ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-023", screen = "cashier.register.screen")
        PosRegisterErrorReason.ORDER_REPLACE_REJECTED ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-024", screen = "cashier.register.screen")
        PosRegisterErrorReason.ORDER_REPLACE_NOT_STAGED ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-025", screen = "cashier.register.screen")
        PosRegisterErrorReason.CHANNEL_SWITCH_CANCEL_FAILED ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-026", screen = "cashier.register.screen")
        PosRegisterErrorReason.ORDER_CREATE_REJECTED ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-027", screen = "cashier.register.screen")
        PosRegisterErrorReason.ORDER_CREATE_NOT_STAGED ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-028", screen = "cashier.register.screen")
        PosRegisterErrorReason.ORDER_CREATE_TRANSPORT_ERROR ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-029", screen = "cashier.register.screen")
        PosRegisterErrorReason.SALE_FINALIZE_REJECTED ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-030", screen = "cashier.register.screen")
        PosRegisterErrorReason.ORDER_STOCK_OR_ROUTE_UNAVAILABLE ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-031", screen = "cashier.register.screen")
        PosRegisterErrorReason.SALE_INSUFFICIENT_STOCK ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-032", screen = "cashier.register.screen")
        PosRegisterErrorReason.SALE_FINALIZE_NOT_STAGED ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-033", screen = "cashier.register.screen")
        PosRegisterErrorReason.SALE_FINALIZE_TRANSPORT_ERROR ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-034", screen = "cashier.register.screen")
        PosRegisterErrorReason.RECOVERY_RECORDED_REJECTION ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-035", screen = "cashier.register.screen")
        PosRegisterErrorReason.SALE_REVISION_CONFLICT ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-036", screen = "cashier.register.screen")
        PosRegisterErrorReason.ORDER_INSUFFICIENT_STOCK ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-037", screen = "cashier.register.screen")
        PosRegisterErrorReason.ORDER_MISSING_SALES_ROUTE ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-038", screen = "cashier.register.screen")
        PosRegisterErrorReason.ORDER_CASH_HANDLING_REQUIRED ->
            Notice(msg, error = true, modifier = liveMod, code = "POS-REG-040", screen = "cashier.register.screen")
    }
}
