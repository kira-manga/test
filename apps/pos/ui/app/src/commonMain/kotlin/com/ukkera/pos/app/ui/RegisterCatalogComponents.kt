package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.app.resources.*

internal data class RegisterCategoryIndex(
    val categories: List<String>,
    val categoryBySkuId: Map<DomainId, String>,
)

private val SKU_CODE_PREFIX_REGEX = Regex("^([A-Za-z]{2,8})[-_/\\s].+")

internal fun extractRegisterCategories(
    skus: List<LocalRecord>,
    language: AppLanguage,
    foodEnabled: Boolean = true,
): RegisterCategoryIndex {
    if (skus.size < 2) return RegisterCategoryIndex(emptyList(), emptyMap())

    // 1. Prefer explicit category / group / department metadata on SKU records when present.
    val explicitMap = LinkedHashMap<DomainId, String>()
    for (sku in skus) {
        val catVal = sku.values.firstOrNull { entry ->
            val en = entry.label.english.lowercase()
            val ar = entry.label.arabic
            en.contains("category") || en.contains("group") || en.contains("department") ||
                en.contains("section") || ar.contains("فئة") || ar.contains("مجموعة") || ar.contains("قسم")
        }?.value
        val display = catVal?.let { language.text(it).ifBlank { it.english }.trim() }
        if (!display.isNullOrBlank() && display != "—" && display != "-") {
            explicitMap[sku.reference.id] = display
        }
    }
    val explicitDistinct = explicitMap.values.distinct()
    if (explicitDistinct.size >= 2) {
        val otherLabel = posResolvedText(language, Res.string.pos_w12_b2_category_other_en, Res.string.pos_w12_b2_category_other_ar)
        val fullMap = LinkedHashMap<DomainId, String>(skus.size)
        for (sku in skus) {
            fullMap[sku.reference.id] = explicitMap[sku.reference.id] ?: otherLabel
        }
        val ordered = fullMap.values.distinct()
        return RegisterCategoryIndex(ordered, fullMap)
    }

    // 2. Prefix fallback from SKU code (e.g. COF-001, BAK-002).
    val prefixMap = LinkedHashMap<DomainId, String>()
    for (sku in skus) {
        val code = sku.status?.english?.trim().orEmpty()
        val match = SKU_CODE_PREFIX_REGEX.matchEntire(code)
        if (match != null) {
            prefixMap[sku.reference.id] = match.groupValues[1].uppercase()
        }
    }
    if (prefixMap.values.distinct().size >= 2) {
        val otherLabel = posResolvedText(language, Res.string.pos_w12_b2_category_other_en, Res.string.pos_w12_b2_category_other_ar)
        val fullMap = LinkedHashMap<DomainId, String>(skus.size)
        for (sku in skus) {
            fullMap[sku.reference.id] = prefixMap[sku.reference.id] ?: otherLabel
        }
        return RegisterCategoryIndex(fullMap.values.distinct(), fullMap)
    }

    // 3. Semantic food/café group fallback applies only to food-enabled stores; never leak
    //    Coffee/Bakery buckets onto Supermarket, Clothing, or general Retail stores.
    if (!foodEnabled) return RegisterCategoryIndex(emptyList(), emptyMap())

    val coffeeLabel = posResolvedText(language, Res.string.pos_w12_b2_category_coffee_en, Res.string.pos_w12_b2_category_coffee_ar)
    val bakeryLabel = posResolvedText(language, Res.string.pos_w12_b2_category_bakery_en, Res.string.pos_w12_b2_category_bakery_ar)
    val drinksLabel = posResolvedText(language, Res.string.pos_w12_b2_category_drinks_en, Res.string.pos_w12_b2_category_drinks_ar)
    val freshLabel = posResolvedText(language, Res.string.pos_w12_b2_category_fresh_en, Res.string.pos_w12_b2_category_fresh_ar)
    val otherLabel = posResolvedText(language, Res.string.pos_w12_b2_category_other_en, Res.string.pos_w12_b2_category_other_ar)
    val semanticMap = LinkedHashMap<DomainId, String>(skus.size)
    for (sku in skus) {
        val norm = sku.title.english.lowercase()
        val bucket = when {
            norm.contains("espresso") || norm.contains("turkish") || norm.contains("americano") ||
                norm.contains("cappuccino") || norm.contains("latte") || norm.contains("mocha") ||
                norm.contains("coffee") || norm.contains("tea") || norm.contains("peppermint") -> coffeeLabel
            norm.contains("croissant") || norm.contains("pastry") || norm.contains("cake") ||
                norm.contains("bread") || norm.contains("bakery") || norm.contains("muffin") ||
                norm.contains("donut") || norm.contains("cookie") -> bakeryLabel
            norm.contains("juice") || norm.contains("water") ||
                norm.contains("soda") || norm.contains("drink") || norm.contains("cola") ||
                norm.contains("smoothie") -> drinksLabel
            norm.contains("salad") || norm.contains("sandwich") ||
                norm.contains("burger") || norm.contains("pizza") || norm.contains("meal") -> freshLabel
            else -> otherLabel
        }
        semanticMap[sku.reference.id] = bucket
    }
    val semanticDistinct = semanticMap.values.distinct()
    return if (semanticDistinct.size >= 2) {
        RegisterCategoryIndex(semanticDistinct, semanticMap)
    } else {
        RegisterCategoryIndex(emptyList(), emptyMap())
    }
}

@Composable
internal fun RegisterCategoryFilterBar(
    categories: List<String>,
    selectedCategory: String?,
    enabled: Boolean,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (categories.size < 2) return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PosChip(
            selected = selectedCategory == null,
            enabled = enabled,
            onClick = { onSelect(null) },
            label = posText(Res.string.pos_w12_b2_category_all_en, Res.string.pos_w12_b2_category_all_ar),
        )
        categories.forEach { category ->
            PosChip(
                selected = selectedCategory == category,
                enabled = enabled,
                onClick = { onSelect(if (selectedCategory == category) null else category) },
                label = category,
            )
        }
    }
}

@Composable
internal fun RegisterCatalogEmptyOrUnavailableState(
    readProblem: LocalServiceProblem?,
    searchQuery: String,
    onRefresh: () -> Unit,
    onClearSearch: () -> Unit,
    onOpenCatalog: () -> Unit,
    modifier: Modifier = Modifier,
    remoteMasterClient: Boolean = false,
) {
    val language = LocalAppLanguage.current
    when {
        readProblem != null -> PosEmptyState(
            glyph = Glyph.WARNING,
            title = posResolvedText(language, Res.string.pos_register_catalog_unavailable_en, Res.string.pos_register_catalog_unavailable_ar),
            subtitle = localReadProblem(readProblem, remoteMasterClient),
            actionLabel = posResolvedText(language, Res.string.pos_register_retry_connection_en, Res.string.pos_register_retry_connection_ar),
            onAction = onRefresh,
            modifier = modifier,
        )
        searchQuery.isNotBlank() -> PosEmptyState(
            glyph = Glyph.SEARCH,
            title = posResolvedText(language, Res.string.pos_register_no_matching_items_en, Res.string.pos_register_no_matching_items_ar),
            subtitle = posResolvedText(language, Res.string.pos_register_try_a_different_name_sku_code_or_cle_en, Res.string.pos_register_try_a_different_name_sku_code_or_cle_ar),
            actionLabel = posResolvedText(language, Res.string.pos_register_clear_search_en, Res.string.pos_register_clear_search_ar),
            onAction = onClearSearch,
            modifier = modifier,
        )
        else -> PosEmptyState(
            glyph = Glyph.GRID,
            title = posResolvedText(language, Res.string.pos_register_no_products_in_catalog_yet_en, Res.string.pos_register_no_products_in_catalog_yet_ar),
            subtitle = posResolvedText(language, Res.string.pos_register_add_items_in_catalog_prices_to_start_en, Res.string.pos_register_add_items_in_catalog_prices_to_start_ar),
            actionLabel = posResolvedText(language, Res.string.pos_register_open_catalog_en, Res.string.pos_register_open_catalog_ar),
            onAction = onOpenCatalog,
            modifier = modifier,
        )
    }
}

internal fun registerCartUnitCount(cart: List<RegisterCartItem>): Int =
    cart.sumOf { item ->
        val canonical = parseCanonicalPositiveDecimal(item.quantity)
        if (canonical != null && !canonical.contains('.')) {
            canonical.toIntOrNull()?.coerceIn(1, 99_999) ?: 1
        } else {
            1
        }
    }

internal fun registerTicketCountLabel(count: Int, language: AppLanguage): String =
    when {
        count <= 0 -> posResolvedText(language, Res.string.pos_register_cart_is_empty_en, Res.string.pos_register_cart_is_empty_ar)
        count == 1 -> posResolvedText(language, Res.string.pos_register_s_1_item_en, Res.string.pos_register_s_1_item_ar)
        count == 2 -> posResolvedText(language, Res.string.pos_register_items_en, Res.string.pos_register_items_ar, language.digits(count.toString()))
        count % 100 in 3..10 -> posResolvedText(language, Res.string.pos_register_items_d64fd9_en, Res.string.pos_register_items_d64fd9_ar, language.digits(count.toString()))
        else -> posResolvedText(language, Res.string.pos_register_items_b8998e_en, Res.string.pos_register_items_b8998e_ar, language.digits(count.toString()))
    }

@Composable
internal fun CompactRegisterCheckoutBar(
    itemCount: Int,
    provisionalSubtotalMinor: Long?,
    busy: Boolean,
    onReview: () -> Unit,
    currency: Currency = Currency.EGP,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val hasItems = itemCount > 0
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        color = if (hasItems) tokens.sidebar.background else SurfaceWhite,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, if (hasItems) tokens.sidebar.border else Outline),
        shadowElevation = if (hasItems) 6.dp else 1.dp,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = if (hasItems) tokens.sidebar.surface else SurfaceSubtle,
                shape = CircleShape,
            ) {
                PosIcon(
                    Glyph.BAG,
                    tint = if (hasItems) tokens.status.success.main else Muted,
                    modifier = Modifier.padding(9.dp).size(18.dp),
                )
            }
            if (hasItems && provisionalSubtotalMinor != null) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        registerTicketCountLabel(itemCount, language),
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.sidebar.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        formatMoneyGrouped(Money(currency, provisionalSubtotalMinor), language),
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = tokens.sidebar.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Text(
                    registerTicketCountLabel(itemCount, language),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (hasItems) tokens.sidebar.text else Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            PosSuccessButton(
                text = posText(Res.string.pos_register_review_pay_en, Res.string.pos_register_review_pay_ar),
                onClick = onReview,
                enabled = hasItems && !busy,
                modifier = Modifier.widthIn(min = 136.dp).testTag(PosTestTags.REGISTER_REVIEW_PAY_BUTTON),
            )
        }
    }
}

@Composable
internal fun RegisterSearchField(
    query: String,
    enabled: Boolean,
    focusRequester: FocusRequester,
    onChange: (String) -> Unit,
    enterHeld: Boolean,
    setEnterHeld: (Boolean) -> Unit,
    onSubmit: () -> Unit,
) {
    val language = LocalAppLanguage.current
    OutlinedTextField(
        value = query,
        onValueChange = { onChange(it.take(128)) },
        enabled = enabled,
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = SurfaceWhite,
            unfocusedContainerColor = SurfaceWhite,
            disabledContainerColor = SurfaceSubtle,
            focusedBorderColor = PrimaryEmerald,
            unfocusedBorderColor = InputOutline,
            disabledBorderColor = Outline,
            focusedLabelColor = PrimaryEmerald,
            unfocusedLabelColor = TextMuted,
            disabledLabelColor = TextMuted,
            focusedPlaceholderColor = TextMuted,
            unfocusedPlaceholderColor = TextMuted,
            disabledPlaceholderColor = TextMuted,
            disabledTextColor = TextMuted,
        ),
        label = { Text(copy(Copy.LOCAL_SEARCH)) },
        placeholder = {
            Text(
                language.text(
                    posLocalText(Res.string.pos_register_scan_barcode_scale_label_or_search_s_en, Res.string.pos_register_scan_barcode_scale_label_or_search_s_ar),
                ),
            )
        },
        leadingIcon = { PosIcon(Glyph.SEARCH, tint = Muted) },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(PosTestTags.REGISTER_SEARCH_INPUT)
            .focusRequester(focusRequester)
            .onFocusChanged { if (!it.isFocused) setEnterHeld(false) }
            .onPreviewKeyEvent { event ->
                if (event.key == Key.Enter || event.key == Key.NumPadEnter) {
                    when (event.type) {
                        KeyEventType.KeyDown -> {
                            if (!enterHeld) {
                                setEnterHeld(true)
                                onSubmit()
                            }
                            true
                        }
                        KeyEventType.KeyUp -> {
                            setEnterHeld(false)
                            true
                        }
                        else -> false
                    }
                } else false
            },
    )
}

private val registerTileAccents: List<Pair<Color, Color>> = listOf(
    Color(0xFFEDE0D4) to Color(0xFF5C3A21), // Warm Espresso Roast
    Color(0xFFFEF3C7) to Color(0xFF92400E), // Warm Caramel Amber
    Color(0xFFFFE4E6) to Color(0xFF9F1239), // Bakery Terracotta Rose
    Color(0xFFE0F2FE) to Color(0xFF0369A1), // Fresh Citrus Sky
    Color(0xFFD1FAE5) to Color(0xFF065F46), // Botanical Emerald
    Color(0xFFCCFBF1) to Color(0xFF0F766E), // Crisp Teal
)

private fun registerTileAccent(titleEn: String, code: String): Pair<Color, Color> {
    val norm = titleEn.lowercase()
    return when {
        norm.contains("espresso") || norm.contains("turkish") || norm.contains("americano") ->
            registerTileAccents[0]
        norm.contains("cappuccino") || norm.contains("latte") || norm.contains("mocha") || norm.contains("coffee") ->
            registerTileAccents[1]
        norm.contains("croissant") || norm.contains("pastry") || norm.contains("cake") || norm.contains("bread") || norm.contains("bakery") ->
            registerTileAccents[2]
        norm.contains("juice") || norm.contains("orange") || norm.contains("water") || norm.contains("soda") || norm.contains("drink") ->
            registerTileAccents[3]
        norm.contains("tea") || norm.contains("mint") || norm.contains("salad") || norm.contains("fresh") ->
            registerTileAccents[4]
        else -> {
            val seed = titleEn.ifBlank { code }
            var hash = 0
            for (ch in seed) hash = 31 * hash + ch.code
            val index = (hash and 0x7FFFFFFF) % registerTileAccents.size
            registerTileAccents[index]
        }
    }
}

internal fun extractSkuSellingPriceValue(sku: LocalRecord): LocalText? {
    val byLabel = sku.values.firstOrNull { entry ->
        val en = entry.label.english.lowercase()
        val ar = entry.label.arabic
        en.contains("price") || en.contains("rate") || ar.contains("السعر") || ar.contains("سعر")
    }
    val matched = byLabel ?: sku.values.firstOrNull { entry ->
        hasExplicitCurrencyToken(entry.value)
    }
    return matched?.value?.takeIf { value ->
        val raw = value.english.ifBlank { value.arabic }.trim()
        raw.isNotEmpty() && raw != "—" && raw != "-"
    }
}

private fun extractSkuSellingPrice(sku: LocalRecord, language: AppLanguage): String? {
    val value = extractSkuSellingPriceValue(sku) ?: return null
    val currency = extractCurrencyFromLocalText(value)
    val minor = extractEgpMinorFromLocalText(value)
    if (minor != null) return formatMoneyGrouped(Money(currency, minor), language)
    val raw = language.text(value).ifBlank { value.english }.trim()
    return formatAmountForLocale(raw, language)
}

private val WHITESPACE_REGEX = Regex("\\s+")

private fun registerTileInitials(name: String, code: String): String {
    val words = name.trim().split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
    val firstWord = words.firstOrNull()
    if (firstWord != null) {
        val firstChar = firstWord.first()
        if (firstChar.code in 0x0600..0x06FF) {
            return firstChar.toString()
        }
        val secondChar = words.getOrNull(1)?.firstOrNull() ?: firstWord.getOrNull(1)
        return buildString {
            append(firstChar.uppercaseChar())
            if (secondChar != null && secondChar.isLetterOrDigit()) append(secondChar.uppercaseChar())
        }
    }
    return code.trim().take(2).uppercase().ifEmpty { "•" }
}

@Composable
internal fun RegisterProductTile(
    sku: LocalRecord,
    quantityInCart: String?,
    enabled: Boolean,
    onAdd: () -> Unit,
) {
    val language = LocalAppLanguage.current
    val name = language.text(sku.title)
    val code = sku.status?.let(language::text).orEmpty()
    val priceDisplay = remember(sku, language) { extractSkuSellingPrice(sku, language) }
    val addDesc = copy(Copy.ADD_ITEM, name)
    val inCart = quantityInCart != null
    val (badgeBg, badgeFg) = remember(sku.reference.id, code, sku.title.english) {
        registerTileAccent(sku.title.english, code)
    }
    val initials = remember(name, code) { registerTileInitials(name, code) }

    val tokens = LocalUkkeraTokens.current
    Surface(
        onClick = onAdd,
        enabled = enabled,
        color = if (inCart) tokens.brand.container else tokens.surface.card,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(if (inCart) 2.dp else 1.dp, if (inCart) tokens.brand.primary else tokens.border.default),
        shadowElevation = if (inCart) 2.dp else 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 136.dp)
            .visibleKeyboardFocus()
            .semantics {
                role = Role.Button
                contentDescription = addDesc
            },
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(color = badgeBg, shape = RoundedCornerShape(10.dp)) {
                    Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                        Text(
                            initials,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = badgeFg,
                            maxLines = 1,
                        )
                    }
                }
                if (quantityInCart != null) {
                    Surface(color = tokens.brand.primary, shape = RoundedCornerShape(999.dp)) {
                        val qtyBadgeArg = if (language == AppLanguage.ARABIC) {
                            BilingualRtlFormatting.isolateCode(language.digits(quantityInCart.replace('.', '٫')))
                        } else {
                            quantityInCart
                        }
                        Text(
                            posText(Res.string.pos_register_cart_qty_badge_en, Res.string.pos_register_cart_qty_badge_ar, qtyBadgeArg),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = tokens.text.onBrand,
                            maxLines = 1,
                        )
                    }
                } else {
                    Surface(color = tokens.surface.sunken, shape = CircleShape) {
                        PosIcon(
                            Glyph.PLUS,
                            tint = tokens.brand.action,
                            modifier = Modifier.padding(7.dp).size(15.dp),
                        )
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    name,
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.text.primary,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!priceDisplay.isNullOrBlank()) {
                    Text(
                        priceDisplay,
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = tokens.brand.primaryDark,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (code.isNotBlank()) {
                    Text(
                        BilingualRtlFormatting.isolateCode(code),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Normal,
                            fontFeatureSettings = "tnum",
                        ),
                        color = tokens.text.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    if (inCart) {
                        posText(Res.string.pos_register_in_ticket_en, Res.string.pos_register_in_ticket_ar)
                    } else {
                        posText(Res.string.pos_register_tap_to_add_en, Res.string.pos_register_tap_to_add_ar)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (inCart) tokens.brand.onContainer else tokens.text.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (inCart) {
                    PosIcon(Glyph.PLUS, tint = tokens.brand.primary, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}
