package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.ProductUnitConversion
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.types.BusinessDate
import com.ukkera.pos.types.CanonicalSha256
import com.ukkera.pos.types.Code
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UnitConversionRate
import com.ukkera.pos.types.UtcInstant
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

private val MULTI_HYPHEN_REGEX = Regex("-+")
private val OPENING_QTY_REGEX = Regex("^([0-9]+)(?:\\.([0-9]+))?$")

/**
 * Generates a clean, valid ASCII SKU code from product name when the user leaves SKU blank.
 * Guarantees only printable ASCII `[0x21..0x7e]` characters (required by [LocalCompanySkuDraft]).
 */
internal fun suggestQuickSkuCode(englishName: String, arabicName: String, fallbackId: DomainId): String {
    val asciiSlug = englishName.trim().uppercase()
        .map { if (it in 'A'..'Z' || it in '0'..'9') it else '-' }
        .joinToString("")
        .replace(MULTI_HYPHEN_REGEX, "-")
        .trim('-')
        .take(12)
    val suffix = fallbackId.value.filter { it.isLetterOrDigit() }.takeLast(4).uppercase()
    return if (asciiSlug.isNotEmpty()) "$asciiSlug-$suffix" else "PRD-$suffix"
}

private val DEFAULT_STANDARD_UNIT_NAMESPACE: DomainId = DomainId("00000000-0000-5000-8000-000000000001")

/**
 * Deterministic company-scoped canonical unit [DomainId] (UUIDv5 layout) for standard catalog
 * units (`EA`, `KG`, `L`). Ensures consecutive products created for the same company share the
 * exact same `baseUnitId` for each unit code and never collide with `catalog.unit_definition_conflict`.
 */
internal fun canonicalStandardUnitId(companyId: DomainId, unitCode: String): DomainId {
    val hex = CanonicalSha256.digestHex(
        "ukkera.pos.catalog.standard-unit.v1|${companyId.value}|${unitCode.trim().uppercase()}",
    )
    val versionByte = ((hex.substring(12, 14).toInt(16) and 0x0f) or 0x50).toString(16).padStart(2, '0')
    val variantByte = ((hex.substring(16, 18).toInt(16) and 0x3f) or 0x80).toString(16).padStart(2, '0')
    val uuid = buildString(36) {
        append(hex, 0, 8); append('-')
        append(hex, 8, 12); append('-')
        append(versionByte); append(hex, 14, 16); append('-')
        append(variantByte); append(hex, 18, 20); append('-')
        append(hex, 20, 32)
    }
    return DomainId(uuid)
}

/**
 * Deterministic SKU-scoped canonical lot [DomainId] (UUIDv5 layout) from a human-entered
 * batch/lot code (e.g. `LOT-20260715-AB12`).
 */
internal fun canonicalLotId(skuId: DomainId, lotCode: String): DomainId {
    val normalized = normalizeLocalDigits(lotCode).trim().uppercase()
    val hex = CanonicalSha256.digestHex("ukkera.pos.inventory.lot.v1|${skuId.value}|$normalized")
    val versionByte = ((hex.substring(12, 14).toInt(16) and 0x0f) or 0x50).toString(16).padStart(2, '0')
    val variantByte = ((hex.substring(16, 18).toInt(16) and 0x3f) or 0x80).toString(16).padStart(2, '0')
    val uuid = buildString(36) {
        append(hex, 0, 8); append('-')
        append(hex, 8, 12); append('-')
        append(versionByte); append(hex, 14, 16); append('-')
        append(variantByte); append(hex, 18, 20); append('-')
        append(hex, 20, 32)
    }
    return DomainId(uuid)
}

/**
 * Resolves a human-entered batch/lot code (or an explicit canonical UUID) to a [DomainId].
 * Returns `null` if blank.
 */
internal fun resolveQuickStockLotId(skuId: DomainId, lotCode: String?): DomainId? {
    val trimmed = lotCode?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    return try {
        DomainId(trimmed)
    } catch (_: IllegalArgumentException) {
        canonicalLotId(skuId, trimmed)
    }
}

/** Auto-suggests an everyday human batch code such as `LOT-20260715-A1B2`. */
internal fun suggestDefaultLotCode(
    now: kotlin.time.Instant = Clock.System.now(),
    seedId: DomainId = DomainId.random(),
): String {
    val todayCompact = epochMillisToIsoDate(now.toEpochMilliseconds()).replace("-", "")
    val suffix = seedId.value.filter { it.isLetterOrDigit() }.takeLast(4).uppercase()
    return "LOT-$todayCompact-$suffix"
}

/**
 * Converts a picked ISO `YYYY-MM-DD` expiry date into an end-of-day UTC instant (`T23:59:59Z`)
 * so same-day goods do not spuriously fail `now < expiresAt`.
 */
internal fun expiryDateIsoToEndOfDayUtc(dateIso: String?): UtcInstant? {
    val clean = dateIso?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return try {
        BusinessDate.parseCanonical(clean)
        UtcInstant.parseCanonical("${clean}T23:59:59Z")
    } catch (_: IllegalArgumentException) {
        null
    }
}

internal data class QuickAddExpiryToggleResult(
    val tracking: LocalCompanyStockTracking,
    val requiresExpiry: Boolean,
    val lotAutoSelectedByExpiry: Boolean,
)

/**
 * Handles the Quick Add "Track expiry date" switch without trapping the user in `LOT` mode:
 * turning it ON auto-selects `LOT` (remembering whether `LOT` was auto-selected), and turning it
 * back OFF restores `QUANTITY` unless the user explicitly picked `LOT`.
 */
internal fun applyQuickAddExpiryToggle(
    currentTracking: LocalCompanyStockTracking,
    currentAutoSelected: Boolean,
    enabledExpiry: Boolean,
): QuickAddExpiryToggleResult = if (enabledExpiry) {
    val autoSelected = currentAutoSelected || currentTracking != LocalCompanyStockTracking.LOT
    QuickAddExpiryToggleResult(
        tracking = LocalCompanyStockTracking.LOT,
        requiresExpiry = true,
        lotAutoSelectedByExpiry = autoSelected,
    )
} else {
    val nextTracking = if (currentAutoSelected && currentTracking == LocalCompanyStockTracking.LOT) {
        LocalCompanyStockTracking.QUANTITY
    } else {
        currentTracking
    }
    QuickAddExpiryToggleResult(
        tracking = nextTracking,
        requiresExpiry = false,
        lotAutoSelectedByExpiry = false,
    )
}

/**
 * Builds a complete, cryptographically valid [LocalCompanySkuDraft] from everyday store inputs.
 */
internal fun normalizeQuickPriceInput(raw: String): String {
    val digits = normalizeLocalNumber(raw).trim()
    // Accept everyday comma decimals (e.g. "12,50" -> "12.50") when no dot is present.
    return if (',' in digits && '.' !in digits) digits.replace(',', '.') else digits
}

// Matches ExactDecimal.isBoundedDecimal (no leading zeros like "01.50", max 4 fractional digits).
private val EXACT_DECIMAL_PRICE_REGEX = Regex("^(?:0|[1-9]\\d*)(?:\\.\\d{1,4})?$")
private val QUICK_CODE_REGEX = Regex("^[A-Za-z0-9._:/-]{1,64}$")

internal fun isValidQuickPrice(raw: String): Boolean {
    val normalized = normalizeQuickPriceInput(raw)
    if (!EXACT_DECIMAL_PRICE_REGEX.matches(normalized)) return false
    return normalized.any { it in '1'..'9' }
}

internal fun isValidQuickSkuCode(raw: String): Boolean {
    val trimmed = normalizeLocalDigits(raw).trim()
    return trimmed.isEmpty() || QUICK_CODE_REGEX.matches(trimmed)
}

internal fun isValidQuickBarcodes(raw: String): Boolean {
    val items = raw.lines()
        .flatMap { it.split(',') }
        .map { normalizeLocalDigits(it).trim() }
        .filter { it.isNotEmpty() }
    return items.all { QUICK_CODE_REGEX.matches(it) }
}

internal fun buildQuickProductSkuDraft(
    englishName: String,
    arabicName: String,
    sellingPriceEgp: String,
    skuCodeInput: String,
    barcodeInput: String,
    baseUnitCode: String,
    unitDimension: UnitDimension,
    quantityScale: Int,
    taxCategory: String,
    taxPercent: String,
    taxInclusion: LocalCompanyPriceTaxInclusion,
    canPurchase: Boolean,
    publicationId: DomainId = DomainId.random(),
    skuId: DomainId = DomainId.random(),
    productId: DomainId = DomainId.random(),
    companyId: DomainId? = null,
    baseUnitId: DomainId = canonicalStandardUnitId(companyId ?: DEFAULT_STANDARD_UNIT_NAMESPACE, baseUnitCode),
    priceRuleId: DomainId = DomainId.random(),
    taxPolicyId: DomainId = DomainId.random(),
    tracking: LocalCompanyStockTracking = LocalCompanyStockTracking.QUANTITY,
    requiresExpiry: Boolean = false,
    packEnabled: Boolean = false,
    packUnitCode: String = "PACK",
    unitsPerPack: Int = 12,
    packUnitId: DomainId? = null,
    conversionId: DomainId = DomainId.random(),
): LocalCompanySkuDraft? {
    val cleanEn = englishName.trim()
    val cleanAr = arabicName.trim()
    val cleanPrice = normalizeQuickPriceInput(sellingPriceEgp)
    val cleanTaxPercent = normalizeLocalNumber(taxPercent).trim()
    if ((cleanEn.isEmpty() && cleanAr.isEmpty()) || !isValidQuickPrice(cleanPrice)) return null
    val resolvedCode = normalizeLocalDigits(skuCodeInput).trim().ifEmpty { suggestQuickSkuCode(cleanEn, cleanAr, skuId) }
    val barcodes = barcodeInput.lines()
        .flatMap { it.split(',') }
        .map { normalizeLocalDigits(it).trim() }
        .filter { it.isNotEmpty() }
        .distinct()
    val effectiveDimension = if (tracking == LocalCompanyStockTracking.SERIAL) UnitDimension.COUNT else unitDimension
    val effectiveScale = if (tracking == LocalCompanyStockTracking.SERIAL) 0 else quantityScale
    val effectiveRequiresExpiry = requiresExpiry && tracking == LocalCompanyStockTracking.LOT
    val unit = CatalogUnit(
        id = baseUnitId,
        code = Code.exact(baseUnitCode),
        dimension = effectiveDimension,
        maximumScale = effectiveScale,
    )
    val cleanPackCode = packUnitCode.trim().uppercase()
    val includePack = packEnabled && unitsPerPack >= 2 && cleanPackCode.isNotEmpty() &&
        !cleanPackCode.equals(baseUnitCode.trim(), ignoreCase = true)
    val packUnit = if (includePack) {
        val unitNamespace = companyId ?: DEFAULT_STANDARD_UNIT_NAMESPACE
        val defaultPackId = canonicalStandardUnitId(unitNamespace, "${effectiveDimension.name}:$cleanPackCode")
        val resolvedPackId = (packUnitId ?: defaultPackId).let { candidate ->
            if (candidate == baseUnitId) {
                canonicalStandardUnitId(unitNamespace, "PACK:${effectiveDimension.name}:$cleanPackCode")
            } else {
                candidate
            }
        }
        CatalogUnit(
            id = resolvedPackId,
            code = Code.exact(cleanPackCode),
            dimension = effectiveDimension,
            maximumScale = 0,
        )
    } else {
        null
    }
    val conversions = if (packUnit != null) {
        listOf(
            ProductUnitConversion(
                id = conversionId,
                revision = Revision(0),
                productId = productId,
                sourceUnitId = packUnit.id,
                targetUnitId = baseUnitId,
                rate = UnitConversionRate.ratio(unitsPerPack.toLong(), 1L),
            ),
        )
    } else {
        emptyList()
    }
    return try {
        LocalCompanySkuDraft(
            publicationId = publicationId,
            skuId = skuId,
            productId = productId,
            baseUnitId = baseUnitId,
            priceRuleId = priceRuleId,
            taxPolicyId = taxPolicyId,
            englishName = cleanEn.ifEmpty { cleanAr },
            arabicName = cleanAr.ifEmpty { cleanEn },
            code = resolvedCode,
            barcodes = barcodes,
            unitPriceEgp = cleanPrice,
            taxCategory = taxCategory,
            taxPercent = cleanTaxPercent,
            taxInclusion = taxInclusion,
            canPurchase = canPurchase,
            quantityScale = effectiveScale,
            tracking = tracking,
            requiresExpiry = effectiveRequiresExpiry,
            unitDefinitions = listOfNotNull(unit, packUnit),
            conversions = conversions,
        ).also { it.validatePublicationInput() }
    } catch (_: IllegalArgumentException) {
        null
    }
}

internal enum class QuickOpeningStockOutcome {
    POSTED,
    PENDING_RECOVERY,
    SKIPPED,
}

internal data class QuickAddPublishedSummary(
    val displayName: LocalText,
    val openingStockPosted: Boolean,
    val openingStockSkipped: Boolean = false,
)

internal fun shouldAutoCloseQuickAddAfterSave(
    ackConfirmed: Boolean,
    stockOutcome: QuickOpeningStockOutcome,
): Boolean = ackConfirmed && stockOutcome != QuickOpeningStockOutcome.PENDING_RECOVERY

internal fun normalizeQuickOpeningQty(raw: String, scale: Int): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val normalized = buildString(trimmed.length) {
        for (ch in trimmed) {
            when (ch) {
                in '\u0660'..'\u0669' -> append(('0'.code + (ch.code - 0x0660)).toChar())
                in '\u06F0'..'\u06F9' -> append(('0'.code + (ch.code - 0x06F0)).toChar())
                '\u066B', ',' -> append('.')
                else -> append(ch)
            }
        }
    }
    val match = OPENING_QTY_REGEX.matchEntire(normalized) ?: return null
    val intPart = match.groupValues[1].trimStart('0').ifEmpty { "0" }
    val fracPart = match.groupValues[2]
    if (fracPart.length > scale) return null
    if (intPart == "0" && fracPart.all { it == '0' }) return null
    return if (scale == 0) intPart else "$intPart.${fracPart.padEnd(scale, '0')}"
}

/**
 * Shared 2-column responsive layout helper for Catalog, Pricing, Releases, and Purchasing cards:
 * places [first] and [second] side-by-side when available width is `>= 640.dp`, stacked cleanly on compact phones.
 */
@Composable
internal fun Wave17ResponsivePair(
    modifier: Modifier = Modifier,
    breakpoint: Dp = 640.dp,
    spacing: Dp = 12.dp,
    first: @Composable () -> Unit,
    second: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        if (maxWidth >= breakpoint) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing),
                verticalAlignment = Alignment.Top,
            ) {
                Box(Modifier.weight(1f)) { first() }
                Box(Modifier.weight(1f)) { second() }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing),
            ) {
                first()
                second()
            }
        }
    }
}

/** Crisp icon-badged card header matching the Wave 16 Drawer Hub visual standard. */
@Composable
internal fun Wave17IconHeader(
    glyph: Glyph,
    title: String,
    subtitle: String? = null,
    badge: String? = null,
    badgeCaution: Boolean = false,
    badgeError: Boolean = false,
    badgeInfo: Boolean = true,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val tokens = LocalUkkeraTokens.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            color = tokens.brand.container,
            shape = RoundedCornerShape(tokens.radius.lg),
            border = BorderStroke(1.dp, tokens.brand.containerBorder),
        ) {
            PosIcon(
                glyph = glyph,
                tint = tokens.brand.action,
                modifier = Modifier.padding(9.dp).size(20.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = tokens.text.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .semantics { heading() },
                )
                if (!badge.isNullOrBlank()) {
                    StatusPill(
                        text = badge,
                        caution = badgeCaution,
                        error = badgeError,
                        info = badgeInfo && !badgeCaution && !badgeError,
                    )
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.text.secondary,
                )
            }
        }
        trailing?.invoke()
    }
}

/** Localized wrapper around [PosInfoDetailsButton] for catalog/pricing/release/food panels. */
@Composable
internal fun Wave18InfoDetailsButton(
    title: String,
    entries: List<PosTechnicalDetailEntry>,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    testTag: String? = null,
    contentDescription: String? = null,
    extraContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    PosInfoDetailsButton(
        title = title,
        entries = entries,
        subtitle = subtitle,
        closeLabel = posText(Res.string.pos_w18_cp_close_en, Res.string.pos_w18_cp_close_ar),
        copyLabel = posText(Res.string.pos_w18_cp_copy_en, Res.string.pos_w18_cp_copy_ar),
        copiedLabel = posText(Res.string.pos_w18_cp_copied_en, Res.string.pos_w18_cp_copied_ar),
        modifier = modifier,
        testTag = testTag,
        contentDescription = contentDescription,
        extraContent = extraContent,
    )
}

/** Clean tabular key-value summary row for review & preview cards. */
@Composable
internal fun Wave17SummaryRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUkkeraTokens.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = tokens.text.secondary,
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Medium,
            color = tokens.text.primary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Effortless 1-step commercial Add Product card.
 *
 * Silently runs the genuine cryptographic prepare -> sign -> stageActivation -> submit -> acknowledge
 * pipeline in the background so store owners add products in one click while keeping full signing
 * verification, key custody, and Master-enforced RBAC intact.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalQuickAddProductCard(
    runtime: UkkeraRuntime,
    token: NavigationToken,
    parentReady: Boolean,
    mayStartNew: Boolean,
    guardChanged: (draft: Boolean, working: Boolean) -> Unit,
    employeeAccessDenied: () -> Unit,
    onPublished: (NavigationToken) -> Unit,
    onPendingRecovery: (NavigationToken) -> Unit,
    onClose: () -> Unit,
    workHost: PublicationCardWorkHost? = null,
    blockedByWorking: Boolean = false,
    blockedByRecovery: Boolean = false,
    blockedByAttachment: Boolean = false,
    onRefreshBlocked: (() -> Unit)? = null,
    onPublishedSummary: ((NavigationToken, QuickAddPublishedSummary) -> Unit)? = null,
) {
    val session = runtime.localSessionFor(token) ?: return
    val presentation by runtime.presentation.collectAsState()
    val attachmentKey = presentation.localAttachment
    val branchCurrency = presentation.display?.branchCurrency ?: Currency.EGP
    val foodWorkflowEnabled = presentation.display?.uiHints?.allowedWorkflows?.contains(LocalWorkflow.FOOD) != false
    val gateway = remember(session, attachmentKey) { session.companyCatalog }
    val language = LocalAppLanguage.current
    if (!gateway.configured) {
        Notice(
            posText(
                Res.string.pos_admin_native_local_company_publication_is_en,
                Res.string.pos_admin_native_local_company_publication_is_ar,
            ),
            info = true,
        )
        return
    }

    val fallbackScope = rememberCoroutineScope()
    val effectiveWorkHost = workHost ?: remember(fallbackScope) { PublicationCardWorkHost(fallbackScope) }
    val cardWorkKey = "quick-add-product"
    val hostWorking by effectiveWorkHost.isWorking(cardWorkKey).collectAsState()
    val latestToken by rememberUpdatedState(token)
    val latestGuard by rememberUpdatedState(guardChanged)
    val latestDenied by rememberUpdatedState(employeeAccessDenied)
    val latestPublished by rememberUpdatedState(onPublished)
    val latestPublishedSummary by rememberUpdatedState(onPublishedSummary)
    val latestPendingRecovery by rememberUpdatedState(onPendingRecovery)

    var englishName by remember(session, attachmentKey) { mutableStateOf("") }
    var arabicName by remember(session, attachmentKey) { mutableStateOf("") }
    var priceEgp by remember(session, attachmentKey) { mutableStateOf("") }
    var nameTouched by remember(session, attachmentKey) { mutableStateOf(false) }
    var priceTouched by remember(session, attachmentKey) { mutableStateOf(false) }
    var skuCode by remember(session, attachmentKey) { mutableStateOf("") }
    var barcode by remember(session, attachmentKey) { mutableStateOf("") }
    var baseUnitCode by remember(session, attachmentKey) { mutableStateOf("EA") }
    var unitDimension by remember(session, attachmentKey) { mutableStateOf(UnitDimension.COUNT) }
    var quantityScale by remember(session, attachmentKey) { mutableIntStateOf(0) }
    var taxCategory by remember(session, attachmentKey) { mutableStateOf("VAT_STANDARD") }
    var taxPercent by remember(session, attachmentKey) { mutableStateOf("14") }
    var taxInclusion by remember(session, attachmentKey) { mutableStateOf(LocalCompanyPriceTaxInclusion.INCLUDED) }
    var canPurchase by remember(session, attachmentKey) { mutableStateOf(true) }
    var productTemplate by remember(session, attachmentKey) { mutableStateOf(CompanySkuTemplate.RETAIL) }
    var stockTracking by remember(session, attachmentKey) { mutableStateOf(LocalCompanyStockTracking.QUANTITY) }
    var requiresExpiry by remember(session, attachmentKey) { mutableStateOf(false) }
    var lotAutoSelectedByExpiry by remember(session, attachmentKey) { mutableStateOf(false) }
    var packEnabled by remember(session, attachmentKey) { mutableStateOf(false) }
    var unitsPerPack by remember(session, attachmentKey) { mutableIntStateOf(12) }
    var packUnitCode by remember(session, attachmentKey) { mutableStateOf("PACK") }
    var initialStockQty by remember(session, attachmentKey) { mutableStateOf("") }
    var openingLotCode by remember(session, attachmentKey) { mutableStateOf("") }
    var openingExpiryDateIso by remember(session, attachmentKey) { mutableStateOf<String?>(null) }
    var availableWarehouses by remember(session, attachmentKey) { mutableStateOf<List<LocalRecord>>(emptyList()) }
    var selectedWarehouseRef by remember(session, attachmentKey) { mutableStateOf<LocalRecordReference?>(null) }

    data class QuickAddSubmissionSnapshot(
        val skuId: DomainId,
        val displayName: LocalText,
        val baseUnitCode: String,
        val taxPercent: String,
        val requestedStockQty: String?,
        val targetWarehouseRef: LocalRecordReference?,
        val openingLotId: DomainId?,
        val openingExpiryAt: UtcInstant?,
    )
    var lastSubmissionSnapshot by remember(session, attachmentKey) { mutableStateOf<QuickAddSubmissionSnapshot?>(null) }

    LaunchedEffect(stockTracking, initialStockQty.isNotBlank()) {
        if (stockTracking == LocalCompanyStockTracking.LOT && initialStockQty.isNotBlank() && openingLotCode.isBlank()) {
            openingLotCode = suggestDefaultLotCode()
        }
    }

    LaunchedEffect(session, attachmentKey) {
        val loaded = runCatching {
            session.workflows.read(LocalWorkflowQuery(LocalWorkflow.SETUP))
        }.onFailure { if (it is CancellationException) throw it }.getOrNull()
        val activeWarehouses = (loaded as? LocalReadResult.Available)?.page?.records.orEmpty()
            .filter { it.reference.kind == LocalRecordKind.WAREHOUSE && !it.status?.english.equals("Inactive", ignoreCase = true) }
        availableWarehouses = activeWarehouses
        if (selectedWarehouseRef == null || activeWarehouses.none { it.reference.id == selectedWarehouseRef?.id }) {
            selectedWarehouseRef = selectDefaultQuickStockWarehouse(activeWarehouses)?.reference
        }
    }

    var localWorking by remember(session, attachmentKey) { mutableStateOf(false) }
    val working = localWorking || hostWorking
    var activeJob by remember(session, attachmentKey) { mutableStateOf<Job?>(null) }
    var pendingReview by remember(session, attachmentKey) { mutableStateOf<LocalCompanyCatalogReview?>(null) }
    var ownerLogin by remember(session, attachmentKey) { mutableStateOf("") }
    var ownerPassword by remember(session, attachmentKey) { mutableStateOf("") }
    var errorProblem by remember(session, attachmentKey) { mutableStateOf<LocalServiceProblem?>(null) }
    var errorNotice by remember(session, attachmentKey) { mutableStateOf<LocalText?>(null) }
    var errorNoticeCode by remember(session, attachmentKey) { mutableStateOf<String?>(null) }
    var successNotice by remember(session, attachmentKey) { mutableStateOf<LocalText?>(null) }
    var recoveryHandoffActive by remember(session, attachmentKey) { mutableStateOf(false) }

    // Auto-clear recovery lock and stale recovery warning as soon as the pending operation finishes.
    LaunchedEffect(blockedByRecovery, mayStartNew) {
        if (recoveryHandoffActive && !blockedByRecovery && mayStartNew) {
            recoveryHandoffActive = false
            if (errorNoticeCode == PosUiNoticeCodes.CAT_PENDING_RECOVERY) {
                errorNotice = null
                errorNoticeCode = null
            }
        }
    }

    var disposed by remember(session, attachmentKey) { mutableStateOf(false) }
    val hasUnsavedInput = !recoveryHandoffActive && (englishName.isNotBlank() || arabicName.isNotBlank() ||
        priceEgp.isNotBlank() || skuCode.isNotBlank() || barcode.isNotBlank() || initialStockQty.isNotBlank() || pendingReview != null)
    val latestHasUnsavedInput by rememberUpdatedState(hasUnsavedInput)

    LaunchedEffect(session, attachmentKey, hasUnsavedInput, working) {
        latestGuard(hasUnsavedInput, working)
    }
    DisposableEffect(session, attachmentKey) {
        disposed = false
        onDispose {
            disposed = true
            ownerPassword = ""
            if (workHost != null) {
                latestGuard(false, effectiveWorkHost.isWorkingNow(cardWorkKey))
            } else {
                effectiveWorkHost.cancel(cardWorkKey)
                activeJob?.cancel()
                latestGuard(false, false)
            }
        }
    }

    fun handleUnavailable(problem: LocalServiceProblem, native: SelfOwnedInstallationFailureV1? = null, stage: String = "unknown") {
        com.ukkera.pos.diagnostics.PosDiag.warn(
            component = "catalog.quick_add",
            event = "failed",
            fields = buildMap {
                put("stage", stage)
                put("problem", problem.name)
                put("code", PosUiNoticeCodes.codeFor(problem))
                if (native != null) put("nativeReason", native.name)
            },
        )
        ownerPassword = ""
        if (problem == LocalServiceProblem.DENIED && native != SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED) {
            latestDenied()
            return
        }
        if (problem == LocalServiceProblem.SESSION_ENDED) {
            runtime.localSessionEnded(session)
        }
        errorProblem = problem
        errorNotice = null
        errorNoticeCode = null
    }

    suspend fun <T> retryTransientBusy(
        stage: String,
        isRetryLater: (T) -> Boolean,
        block: suspend () -> T,
    ): T {
        val backoffMs = longArrayOf(200L, 400L, 650L)
        var result = block()
        for ((idx, waitMs) in backoffMs.withIndex()) {
            if (!isRetryLater(result)) return result
            com.ukkera.pos.diagnostics.PosDiag.warn(
                component = "catalog.quick_add",
                event = "retry_later_backoff",
                fields = mapOf("stage" to stage, "attempt" to (idx + 1).toString(), "backoffMs" to waitMs.toString()),
            )
            delay(waitMs)
            currentCoroutineContext().ensureActive()
            result = block()
        }
        return result
    }

    suspend fun postOpeningStockForNewSku(
        skuId: DomainId,
        normalizedQty: String,
        warehouseRef: LocalRecordReference,
        lotId: DomainId? = null,
        expiryAt: UtcInstant? = null,
    ): QuickOpeningStockOutcome {
        var needsPendingRecovery = false
        suspend fun submitAndAckStock(stage: String, intent: LocalCommandIntent): LocalOperationResult.Recorded? {
            val staged = session.workflows.stage(intent) as? LocalStageResult.Staged ?: return null
            return when (val result = session.workflows.submit(staged.operation.operationId)) {
                is LocalOperationResult.Recorded -> {
                    when (val ack = session.workflows.acknowledgeRecorded(result.operationId)) {
                        is LocalAcknowledgementResult.Acknowledged -> result
                        is LocalAcknowledgementResult.Unresolved -> {
                            com.ukkera.pos.diagnostics.PosDiag.warn(
                                component = "catalog.quick_add",
                                event = "initial_stock_ack_unresolved",
                                fields = mapOf(
                                    "stage" to stage,
                                    "code" to PosUiNoticeCodes.CAT_PENDING_RECOVERY,
                                    "problem" to ack.problem.name,
                                ),
                            )
                            needsPendingRecovery = true
                            null
                        }
                    }
                }
                is LocalOperationResult.Pending,
                is LocalOperationResult.Unresolved -> {
                    com.ukkera.pos.diagnostics.PosDiag.warn(
                        component = "catalog.quick_add",
                        event = "initial_stock_pending_recovery",
                        fields = mapOf(
                            "stage" to stage,
                            "code" to PosUiNoticeCodes.CAT_PENDING_RECOVERY,
                        ),
                    )
                    needsPendingRecovery = true
                    null
                }
            }
        }
        val skuPage = (session.workflows.read(
            LocalWorkflowQuery(LocalWorkflow.CATALOG, reference = LocalRecordReference(LocalRecordKind.SKU, skuId)),
        ) as? LocalReadResult.Available)?.page ?: return QuickOpeningStockOutcome.SKIPPED
        val skuRef = skuPage.records.firstOrNull { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuId }?.reference
            ?: return QuickOpeningStockOutcome.SKIPPED
        val basisId = DomainId.random()
        val validFrom = UtcInstant(Clock.System.now() - 1.minutes)
        val approveLine = LocalInputLine(
            lineId = DomainId.random(),
            values = listOf(
                LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuRef)),
                LocalScalarInput(LocalField.WAREHOUSE_ID, LocalScalarValue.Reference(warehouseRef)),
                LocalScalarInput(LocalField.MAXIMUM_QUANTITY, LocalScalarValue.Decimal(normalizedQty)),
                LocalScalarInput(LocalField.MAXIMUM_OWNED_VALUE, LocalScalarValue.Decimal("0.00")),
                LocalScalarInput(LocalField.INSPECTION_REQUIRED, LocalScalarValue.Flag(false)),
            ),
        )
        val approved = submitAndAckStock(
            "receiving_approve",
            LocalCommandIntent(
                operationId = OperationId.random(),
                action = LocalAction.RECEIVING_APPROVE,
                formVersion = 1,
                reference = null,
                values = listOf(
                    LocalScalarInput(LocalField.BASIS_ID, LocalScalarValue.Identifier(basisId)),
                    LocalScalarInput(LocalField.MODE, LocalScalarValue.Choice("OPENING")),
                    LocalScalarInput(LocalField.VALID_FROM, LocalScalarValue.Text(validFrom.canonicalString())),
                ),
                lineField = LocalField.LINES,
                lines = listOf(approveLine),
            ),
        ) ?: return if (needsPendingRecovery) QuickOpeningStockOutcome.PENDING_RECOVERY else QuickOpeningStockOutcome.SKIPPED
        if (approved.decision != LocalRecordedDecision.APPLIED) return QuickOpeningStockOutcome.SKIPPED
        val openingPage = (session.workflows.read(
            LocalWorkflowQuery(
                LocalWorkflow.INVENTORY,
                inventory = LocalInventorySection.OPENING,
                reference = LocalRecordReference(LocalRecordKind.SKU, skuId, parentId = basisId),
            ),
        ) as? LocalReadResult.Available)?.page ?: return QuickOpeningStockOutcome.SKIPPED
        val openingForm = openingPage.forms.firstOrNull { it.action == LocalAction.STOCK_OPENING } ?: return QuickOpeningStockOutcome.SKIPPED
        val allocationTemplate = openingForm.openingAllocations?.rows?.firstOrNull()?.initialLine ?: return QuickOpeningStockOutcome.SKIPPED
        val basisRev = openingForm.fields.filterIsInstance<LocalFormField.Scalar>()
            .firstOrNull { it.field == LocalField.EXPECTED_BASIS_REVISION }?.initialValue as? LocalScalarValue.Integer
            ?: return QuickOpeningStockOutcome.SKIPPED
        val openingLineValues = allocationTemplate.values
            .filterNot {
                it.field in setOf(
                    LocalField.NEW_ITEM,
                    LocalField.QUANTITY,
                    LocalField.DISPOSITION,
                    LocalField.ORIGINAL_OWNED_VALUE,
                    LocalField.LOT_ID,
                    LocalField.EXPIRY_AT,
                )
            } + buildList {
            add(LocalScalarInput(LocalField.NEW_ITEM, LocalScalarValue.Flag(true)))
            add(LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal(normalizedQty)))
            add(LocalScalarInput(LocalField.DISPOSITION, LocalScalarValue.Choice("RELEASED")))
            add(LocalScalarInput(LocalField.ORIGINAL_OWNED_VALUE, LocalScalarValue.Decimal("0.00")))
            if (lotId != null) {
                add(LocalScalarInput(LocalField.LOT_ID, LocalScalarValue.Identifier(lotId)))
            }
            if (expiryAt != null) {
                add(LocalScalarInput(LocalField.EXPIRY_AT, LocalScalarValue.Text(expiryAt.canonicalString())))
            }
        }
        val posted = submitAndAckStock(
            "stock_opening",
            LocalCommandIntent(
                operationId = OperationId.random(),
                action = LocalAction.STOCK_OPENING,
                formVersion = openingForm.version,
                reference = LocalRecordReference(LocalRecordKind.SKU, skuId, parentId = basisId),
                values = listOf(
                    LocalScalarInput(LocalField.RECEIPT_ID, LocalScalarValue.Identifier(DomainId.random())),
                    LocalScalarInput(LocalField.BASIS_ID, LocalScalarValue.Identifier(basisId)),
                    LocalScalarInput(LocalField.EXPECTED_BASIS_REVISION, basisRev),
                    LocalScalarInput(LocalField.REASON, LocalScalarValue.Text("quick_add.opening_stock")),
                ),
                lineField = LocalField.LINES,
                lines = listOf(LocalInputLine(DomainId.random(), openingLineValues)),
            ),
        ) ?: return if (needsPendingRecovery) QuickOpeningStockOutcome.PENDING_RECOVERY else QuickOpeningStockOutcome.SKIPPED
        return if (posted.decision == LocalRecordedDecision.APPLIED) QuickOpeningStockOutcome.POSTED else QuickOpeningStockOutcome.SKIPPED
    }

    fun clearFormFields() {
        englishName = ""
        arabicName = ""
        priceEgp = ""
        nameTouched = false
        priceTouched = false
        skuCode = ""
        barcode = ""
        initialStockQty = ""
        openingLotCode = ""
        openingExpiryDateIso = null
        productTemplate = CompanySkuTemplate.RETAIL
        stockTracking = LocalCompanyStockTracking.QUANTITY
        requiresExpiry = false
        lotAutoSelectedByExpiry = false
        packEnabled = false
        unitsPerPack = 12
        packUnitCode = "PACK"
        lastSubmissionSnapshot = null
    }

    suspend fun finishActivation(
        originalActionId: DomainId,
        snapshot: QuickAddSubmissionSnapshot? = lastSubmissionSnapshot,
    ) {
        val stageStarted = kotlin.time.TimeSource.Monotonic.markNow()
        val staged = retryTransientBusy(
            stage = "stageActivation",
            isRetryLater = { it is LocalStageResult.NotStaged && it.problem == LocalServiceProblem.RETRY_LATER },
        ) { gateway.stageActivation(originalActionId) }
        val stageMs = stageStarted.elapsedNow().inWholeMilliseconds
        when (staged) {
            is LocalStageResult.Staged -> {
                val opId = staged.operation.operationId
                val submitStarted = kotlin.time.TimeSource.Monotonic.markNow()
                val submitted = session.workflows.submit(opId)
                val submitMs = submitStarted.elapsedNow().inWholeMilliseconds
                when (submitted) {
                    is LocalOperationResult.Recorded -> {
                        val ackConfirmed = try {
                            when (val ack = session.workflows.acknowledgeRecorded(submitted.operationId)) {
                                is LocalAcknowledgementResult.Acknowledged -> true
                                is LocalAcknowledgementResult.Unresolved -> {
                                    com.ukkera.pos.diagnostics.PosDiag.warn(
                                        component = "catalog.quick_add",
                                        event = "ack_not_confirmed",
                                        fields = mapOf(
                                            "code" to PosUiNoticeCodes.CAT_ACK_PENDING,
                                            "problem" to ack.problem.name,
                                        ),
                                    )
                                    false
                                }
                            }
                        } catch (c: CancellationException) {
                            throw c
                        } catch (failure: Exception) {
                            com.ukkera.pos.diagnostics.PosDiag.warn(
                                component = "catalog.quick_add",
                                event = "ack_exception",
                                fields = mapOf("code" to PosUiNoticeCodes.CAT_ACK_PENDING),
                                error = failure,
                            )
                            false
                        }
                        if (submitted.decision == LocalRecordedDecision.APPLIED) {
                            com.ukkera.pos.diagnostics.PosDiag.info(
                                component = "catalog.quick_add",
                                event = "saved_live",
                                latencyMs = stageMs + submitMs,
                                fields = mapOf(
                                    "stageMs" to stageMs.toString(),
                                    "submitMs" to submitMs.toString(),
                                    "unit" to (snapshot?.baseUnitCode ?: baseUnitCode),
                                    "taxPercent" to (snapshot?.taxPercent ?: taxPercent),
                                    "ackConfirmed" to ackConfirmed.toString(),
                                ),
                            )
                            val publishedSkuId = snapshot?.skuId
                            val requestedStockQty = snapshot?.requestedStockQty
                            val targetWarehouse = snapshot?.targetWarehouseRef
                            var stockOutcome = QuickOpeningStockOutcome.SKIPPED
                            var stockAttempted = false
                            if (ackConfirmed && requestedStockQty != null && targetWarehouse != null && publishedSkuId != null) {
                                stockAttempted = true
                                stockOutcome = try {
                                    postOpeningStockForNewSku(
                                        skuId = publishedSkuId,
                                        normalizedQty = requestedStockQty,
                                        warehouseRef = targetWarehouse,
                                        lotId = snapshot.openingLotId,
                                        expiryAt = snapshot.openingExpiryAt,
                                    )
                                } catch (c: CancellationException) {
                                    throw c
                                } catch (failure: Exception) {
                                    com.ukkera.pos.diagnostics.PosDiag.warn(
                                        component = "catalog.quick_add",
                                        event = "initial_stock_post_failed",
                                        error = failure,
                                    )
                                    QuickOpeningStockOutcome.SKIPPED
                                }
                                com.ukkera.pos.diagnostics.PosDiag.info(
                                    component = "catalog.quick_add",
                                    event = "initial_stock_result",
                                    fields = mapOf(
                                        "skuId" to publishedSkuId.value,
                                        "warehouseId" to targetWarehouse.id.value,
                                        "qty" to requestedStockQty,
                                        "outcome" to stockOutcome.name,
                                    ),
                                )
                            }
                            if (stockOutcome == QuickOpeningStockOutcome.PENDING_RECOVERY) {
                                // Product already published live — clear form fields to prevent duplicate SKU creation.
                                clearFormFields()
                                pendingReview = null
                                ownerPassword = ""
                                recoveryHandoffActive = true
                                errorProblem = null
                                successNotice = null
                                errorNotice = posLocalText(
                                    Res.string.pos_workflow_quick_add_ack_pending_en,
                                    Res.string.pos_workflow_quick_add_ack_pending_ar,
                                )
                                errorNoticeCode = PosUiNoticeCodes.CAT_PENDING_RECOVERY
                                localWorking = false
                                latestGuard(false, false)
                                runtime.notifyPendingChanged()
                                latestPendingRecovery(runtime.navigator.token())
                                return
                            }
                            val savedDisplayName = snapshot?.displayName
                                ?: LocalText(
                                    english = englishName.trim().ifEmpty { arabicName.trim() },
                                    arabic = arabicName.trim().ifEmpty { englishName.trim() },
                                )
                            clearFormFields()
                            pendingReview = null
                            ownerPassword = ""
                            recoveryHandoffActive = false
                            errorProblem = null
                            if (ackConfirmed) {
                                if (stockAttempted && stockOutcome == QuickOpeningStockOutcome.SKIPPED) {
                                    successNotice = posLocalText(
                                        Res.string.pos_workflow_quick_add_saved_live_en,
                                        Res.string.pos_workflow_quick_add_saved_live_ar,
                                    )
                                    errorNotice = posLocalText(
                                        Res.string.pos_workflow_quick_add_saved_stock_skipped_en,
                                        Res.string.pos_workflow_quick_add_saved_stock_skipped_ar,
                                    )
                                    errorNoticeCode = PosUiNoticeCodes.CAT_INITIAL_STOCK_FAILED
                                } else {
                                    errorNotice = null
                                    errorNoticeCode = null
                                    successNotice = when {
                                        stockAttempted && stockOutcome == QuickOpeningStockOutcome.POSTED -> posLocalText(
                                            Res.string.pos_workflow_quick_add_saved_with_stock_en,
                                            Res.string.pos_workflow_quick_add_saved_with_stock_ar,
                                        )
                                        else -> posLocalText(
                                            Res.string.pos_workflow_quick_add_saved_live_en,
                                            Res.string.pos_workflow_quick_add_saved_live_ar,
                                        )
                                    }
                                }
                            } else {
                                successNotice = null
                                errorNotice = posLocalText(
                                    Res.string.pos_workflow_quick_add_ack_pending_en,
                                    Res.string.pos_workflow_quick_add_ack_pending_ar,
                                )
                                errorNoticeCode = PosUiNoticeCodes.CAT_ACK_PENDING
                            }
                            // Release quick-add guard BEFORE triggering catalog refresh, and pass a
                            // FRESH navigation token (releasing the guard increments navigator revision).
                            localWorking = false
                            latestGuard(false, false)
                            runtime.notifyPendingChanged()
                            val freshToken = runtime.navigator.token()
                            latestPublished(freshToken)
                            if (shouldAutoCloseQuickAddAfterSave(ackConfirmed, stockOutcome)) {
                                latestPublishedSummary?.invoke(
                                    freshToken,
                                    QuickAddPublishedSummary(
                                        displayName = savedDisplayName,
                                        openingStockPosted = stockAttempted && stockOutcome == QuickOpeningStockOutcome.POSTED,
                                        openingStockSkipped = stockAttempted && stockOutcome == QuickOpeningStockOutcome.SKIPPED,
                                    ),
                                )
                            }
                        } else {
                            val rejectionCode = if (ackConfirmed) PosUiNoticeCodes.CAT_SUBMIT_REJECTED else PosUiNoticeCodes.CAT_PENDING_RECOVERY
                            com.ukkera.pos.diagnostics.PosDiag.warn(
                                component = "catalog.quick_add",
                                event = "submit_rejected",
                                latencyMs = submitMs,
                                fields = mapOf(
                                    "code" to rejectionCode,
                                    "decision" to submitted.decision.name,
                                    "ackConfirmed" to ackConfirmed.toString(),
                                ),
                            )
                            pendingReview = null
                            // Recorded rejection was already acknowledged (or needs recovery only if ack failed).
                            recoveryHandoffActive = !ackConfirmed
                            errorNotice = submitted.message
                            errorNoticeCode = rejectionCode
                            localWorking = false
                            latestGuard(if (ackConfirmed) latestHasUnsavedInput else false, false)
                            runtime.notifyPendingChanged()
                            if (!ackConfirmed) {
                                latestPendingRecovery(runtime.navigator.token())
                            }
                        }
                    }
                    is LocalOperationResult.Pending,
                    is LocalOperationResult.Unresolved,
                    -> {
                        com.ukkera.pos.diagnostics.PosDiag.warn(
                            component = "catalog.quick_add",
                            event = "submit_pending_recovery",
                            latencyMs = submitMs,
                            fields = mapOf("code" to PosUiNoticeCodes.CAT_PENDING_RECOVERY, "result" to submitted::class.simpleName.orEmpty()),
                        )
                        pendingReview = null
                        recoveryHandoffActive = true
                        errorNotice = posLocalText(
                            Res.string.pos_workflow_quick_add_pending_recovery_en,
                            Res.string.pos_workflow_quick_add_pending_recovery_ar,
                        )
                        errorNoticeCode = PosUiNoticeCodes.CAT_PENDING_RECOVERY
                        localWorking = false
                        latestGuard(false, false)
                        runtime.notifyPendingChanged()
                        latestPendingRecovery(runtime.navigator.token())
                    }
                }
            }
            is LocalStageResult.NotStaged -> handleUnavailable(staged.problem, stage = "stageActivation")
            is LocalStageResult.Uncertain -> {
                com.ukkera.pos.diagnostics.PosDiag.warn(
                    component = "catalog.quick_add",
                    event = "stage_uncertain",
                    latencyMs = stageMs,
                    fields = mapOf("code" to PosUiNoticeCodes.CAT_PENDING_RECOVERY),
                )
                pendingReview = null
                recoveryHandoffActive = true
                errorNotice = posLocalText(
                    Res.string.pos_workflow_quick_add_pending_recovery_en,
                    Res.string.pos_workflow_quick_add_pending_recovery_ar,
                )
                errorNoticeCode = PosUiNoticeCodes.CAT_PENDING_RECOVERY
                localWorking = false
                latestGuard(false, false)
                runtime.notifyPendingChanged()
                latestPendingRecovery(runtime.navigator.token())
            }
        }
    }

    fun startSaveProduct() {
        if (working || !parentReady || !mayStartNew || recoveryHandoffActive) {
            PosUiNoticeCodes.logDisabledBlocker(
                screen = "catalog.quick_add",
                action = "save_product_click_ignored",
                codes = listOfNotNull(
                    PosUiNoticeCodes.CAT_LOADING_BUSY.takeIf { working || blockedByWorking },
                    PosUiNoticeCodes.CAT_PENDING_ACTION_BLOCKS.takeIf { blockedByRecovery || recoveryHandoffActive },
                    PosUiNoticeCodes.CAT_SESSION_REVIEW_REQUIRED.takeIf { blockedByAttachment },
                    PosUiNoticeCodes.CAT_OTHER_FORM_OPEN.takeIf { !parentReady },
                ),
            )
            return
        }
        val skuValid = isValidQuickSkuCode(skuCode)
        val barcodeValid = isValidQuickBarcodes(barcode)
        if (!skuValid || !barcodeValid) {
            com.ukkera.pos.diagnostics.PosDiag.warn(
                component = "catalog.quick_add",
                event = "invalid_sku_or_barcode",
                fields = mapOf(
                    "code" to PosUiNoticeCodes.CAT_INVALID_SKU_BARCODE,
                    "skuValid" to skuValid.toString(),
                    "barcodeValid" to barcodeValid.toString(),
                ),
            )
            errorNotice = posLocalText(
                Res.string.pos_workflow_quick_add_invalid_sku_barcode_en,
                Res.string.pos_workflow_quick_add_invalid_sku_barcode_ar,
            )
            errorNoticeCode = PosUiNoticeCodes.CAT_INVALID_SKU_BARCODE
            return
        }
        val effectiveCanPurchase = when (productTemplate) {
            CompanySkuTemplate.INGREDIENT -> true
            CompanySkuTemplate.FOOD_OUTPUT -> false
            CompanySkuTemplate.RETAIL -> canPurchase
        }
        val effectiveTracking = when (productTemplate) {
            CompanySkuTemplate.FOOD_OUTPUT -> LocalCompanyStockTracking.QUANTITY
            CompanySkuTemplate.INGREDIENT -> if (stockTracking == LocalCompanyStockTracking.SERIAL) LocalCompanyStockTracking.QUANTITY else stockTracking
            CompanySkuTemplate.RETAIL -> stockTracking
        }
        val effectiveExpiry = requiresExpiry && effectiveTracking == LocalCompanyStockTracking.LOT && productTemplate != CompanySkuTemplate.FOOD_OUTPUT
        val draft = buildQuickProductSkuDraft(
            englishName = englishName,
            arabicName = arabicName,
            sellingPriceEgp = priceEgp,
            skuCodeInput = skuCode,
            barcodeInput = barcode,
            baseUnitCode = baseUnitCode,
            unitDimension = unitDimension,
            quantityScale = quantityScale,
            taxCategory = taxCategory,
            taxPercent = taxPercent,
            taxInclusion = taxInclusion,
            canPurchase = effectiveCanPurchase,
            companyId = session.display.companyId,
            tracking = effectiveTracking,
            requiresExpiry = effectiveExpiry,
            packEnabled = packEnabled,
            packUnitCode = packUnitCode,
            unitsPerPack = unitsPerPack,
        )
        if (draft == null) {
            val code = if (!isValidQuickPrice(priceEgp)) PosUiNoticeCodes.CAT_INVALID_PRICE else PosUiNoticeCodes.CAT_INVALID_SKU_BARCODE
            com.ukkera.pos.diagnostics.PosDiag.warn(
                component = "catalog.quick_add",
                event = "invalid_draft_input",
                fields = mapOf(
                    "code" to code,
                    "hasName" to (englishName.isNotBlank() || arabicName.isNotBlank()).toString(),
                    "priceValid" to isValidQuickPrice(priceEgp).toString(),
                ),
            )
            errorNotice = if (code == PosUiNoticeCodes.CAT_INVALID_PRICE) {
                posLocalText(
                    Res.string.pos_workflow_quick_add_invalid_price_en,
                    Res.string.pos_workflow_quick_add_invalid_price_ar,
                )
            } else {
                posLocalText(
                    Res.string.pos_workflow_quick_add_invalid_sku_barcode_en,
                    Res.string.pos_workflow_quick_add_invalid_sku_barcode_ar,
                )
            }
            errorNoticeCode = code
            return
        }
        val openingStockSupported = effectiveTracking != LocalCompanyStockTracking.SERIAL &&
            productTemplate != CompanySkuTemplate.FOOD_OUTPUT
        val rawOpeningQty = if (openingStockSupported) initialStockQty.trim() else ""
        val normalizedOpeningQty = if (rawOpeningQty.isNotEmpty()) {
            normalizeQuickOpeningQty(rawOpeningQty, draft.quantityScale) ?: run {
                com.ukkera.pos.diagnostics.PosDiag.warn(
                    component = "catalog.quick_add",
                    event = "invalid_initial_stock",
                    fields = mapOf("code" to PosUiNoticeCodes.CAT_INVALID_INITIAL_STOCK, "scale" to draft.quantityScale.toString()),
                )
                errorNotice = posLocalText(
                    Res.string.pos_workflow_quick_add_invalid_opening_stock_en,
                    Res.string.pos_workflow_quick_add_invalid_opening_stock_ar,
                )
                errorNoticeCode = PosUiNoticeCodes.CAT_INVALID_INITIAL_STOCK
                return
            }
        } else {
            null
        }
        val openingLotId = if (normalizedOpeningQty != null && effectiveTracking == LocalCompanyStockTracking.LOT) {
            val resolvedLot = resolveQuickStockLotId(draft.skuId, openingLotCode)
            if (resolvedLot == null) {
                errorNotice = posLocalText(
                    Res.string.pos_w19_stock_lot_required_en,
                    Res.string.pos_w19_stock_lot_required_ar,
                )
                errorNoticeCode = PosUiNoticeCodes.CAT_INVALID_INITIAL_STOCK
                return
            }
            resolvedLot
        } else {
            null
        }
        val openingExpiryAt = if (normalizedOpeningQty != null && effectiveExpiry) {
            val parsedExpiry = expiryDateIsoToEndOfDayUtc(openingExpiryDateIso)
            if (parsedExpiry == null) {
                errorNotice = posLocalText(
                    Res.string.pos_w19_stock_expiry_required_en,
                    Res.string.pos_w19_stock_expiry_required_ar,
                )
                errorNoticeCode = PosUiNoticeCodes.CAT_INVALID_INITIAL_STOCK
                return
            }
            if (parsedExpiry <= UtcInstant(Clock.System.now())) {
                errorNotice = posLocalText(
                    Res.string.pos_w19_cat_expiry_future_required_en,
                    Res.string.pos_w19_cat_expiry_future_required_ar,
                )
                errorNoticeCode = PosUiNoticeCodes.CAT_INVALID_INITIAL_STOCK
                return
            }
            parsedExpiry
        } else {
            null
        }
        val submissionSnapshot = QuickAddSubmissionSnapshot(
            skuId = draft.skuId,
            displayName = LocalText(draft.englishName, draft.arabicName),
            baseUnitCode = baseUnitCode,
            taxPercent = taxPercent,
            requestedStockQty = normalizedOpeningQty,
            targetWarehouseRef = selectedWarehouseRef,
            openingLotId = openingLotId,
            openingExpiryAt = openingExpiryAt,
        )
        lastSubmissionSnapshot = submissionSnapshot
        com.ukkera.pos.diagnostics.PosDiag.info(
            component = "catalog.quick_add",
            event = "start",
            fields = mapOf(
                "unit" to submissionSnapshot.baseUnitCode,
                "taxPercent" to submissionSnapshot.taxPercent,
                "supportsAutoSign" to gateway.supportsAutoSign.toString(),
            ),
        )
        localWorking = true
        errorProblem = null
        errorNotice = null
        errorNoticeCode = null
        successNotice = null
        val selectedTemplate = productTemplate
        val launched = effectiveWorkHost.launch(
            cardKey = cardWorkKey,
            onFinally = {
                localWorking = false
                latestGuard(if (disposed) false else latestHasUnsavedInput, false)
            },
        ) {
            try {
                val prepStarted = kotlin.time.TimeSource.Monotonic.markNow()
                val prepared = retryTransientBusy(
                    stage = "prepare",
                    isRetryLater = { it is LocalCompanyCatalogReviewResult.Unavailable && it.problem == LocalServiceProblem.RETRY_LATER },
                ) {
                    when (selectedTemplate) {
                        CompanySkuTemplate.RETAIL -> gateway.prepare(draft)
                        CompanySkuTemplate.INGREDIENT -> gateway.prepareIngredient(LocalCompanyIngredientSkuDraft(draft))
                        CompanySkuTemplate.FOOD_OUTPUT -> gateway.prepareFoodOutput(LocalCompanyFoodOutputSkuDraft(draft))
                    }
                }
                val prepMs = prepStarted.elapsedNow().inWholeMilliseconds
                when (prepared) {
                    is LocalCompanyCatalogReviewResult.Completed -> {
                        finishActivation(prepared.publication.originalActionId, submissionSnapshot)
                    }
                    is LocalCompanyCatalogReviewResult.Review -> {
                        val review = prepared.review
                        if (gateway.supportsAutoSign) {
                            val approveStarted = kotlin.time.TimeSource.Monotonic.markNow()
                            val approved = retryTransientBusy(
                                stage = "autoApprove",
                                isRetryLater = { it is LocalCompanyCatalogApprovalResult.Unavailable && it.problem == LocalServiceProblem.RETRY_LATER },
                            ) { gateway.autoApprove(review) }
                            val approveMs = approveStarted.elapsedNow().inWholeMilliseconds
                            when (approved) {
                                is LocalCompanyCatalogApprovalResult.Completed -> {
                                    com.ukkera.pos.diagnostics.PosDiag.info(
                                        component = "catalog.quick_add",
                                        event = "auto_approve_ok",
                                        latencyMs = prepMs + approveMs,
                                    )
                                    finishActivation(approved.publication.originalActionId, submissionSnapshot)
                                }
                                is LocalCompanyCatalogApprovalResult.Unavailable -> {
                                    if (approved.problem == LocalServiceProblem.NOT_CONFIGURED) {
                                        com.ukkera.pos.diagnostics.PosDiag.info(
                                            component = "catalog.quick_add",
                                            event = "owner_confirm_needed",
                                            fields = mapOf("code" to PosUiNoticeCodes.CAT_OWNER_CONFIRM_REQUIRED),
                                        )
                                        pendingReview = review
                                        ownerLogin = review.displayAction.headLogin
                                    } else {
                                        handleUnavailable(approved.problem, approved.nativeReason, stage = "autoApprove")
                                    }
                                }
                            }
                        } else {
                            com.ukkera.pos.diagnostics.PosDiag.info(
                                component = "catalog.quick_add",
                                event = "owner_confirm_needed",
                                fields = mapOf("code" to PosUiNoticeCodes.CAT_OWNER_CONFIRM_REQUIRED),
                            )
                            pendingReview = review
                            ownerLogin = review.displayAction.headLogin
                        }
                    }
                    is LocalCompanyCatalogReviewResult.Unavailable -> {
                        handleUnavailable(prepared.problem, prepared.nativeReason, stage = "prepare")
                    }
                }
                currentCoroutineContext().ensureActive()
            } catch (c: CancellationException) {
                throw c
            } catch (failure: Exception) {
                com.ukkera.pos.diagnostics.PosDiag.warn("catalog.quick_add", "unexpected_exception", error = failure)
                handleUnavailable(LocalServiceProblem.UNAVAILABLE, stage = "exception")
            }
        }
        if (launched == null) {
            localWorking = false
            latestGuard(if (disposed) false else latestHasUnsavedInput, false)
            com.ukkera.pos.diagnostics.PosDiag.warn("catalog.quick_add", "launch_rejected", fields = mapOf("stage" to "start"))
        }
        activeJob = launched
    }

    fun confirmWithOwnerPassword(review: LocalCompanyCatalogReview) {
        if (working || !parentReady || ownerLogin.isBlank() || ownerPassword.length !in 4..256) return
        val secret = ownerPassword.toCharArray()
        ownerPassword = ""
        localWorking = true
        errorProblem = null
        errorNotice = null
        errorNoticeCode = null
        val launched = effectiveWorkHost.launch(
            cardKey = cardWorkKey,
            secret = secret,
            onFinally = {
                localWorking = false
                latestGuard(if (disposed) false else latestHasUnsavedInput, false)
            },
        ) {
            try {
                val approved = try {
                    gateway.approve(review, ownerLogin.trim(), secret)
                } finally {
                    secret.fill('\u0000')
                }
                when (approved) {
                    is LocalCompanyCatalogApprovalResult.Completed -> {
                        finishActivation(approved.publication.originalActionId)
                    }
                    is LocalCompanyCatalogApprovalResult.Unavailable -> {
                        handleUnavailable(approved.problem, approved.nativeReason, stage = "ownerApprove")
                    }
                }
                currentCoroutineContext().ensureActive()
            } catch (c: CancellationException) {
                throw c
            } catch (failure: Exception) {
                com.ukkera.pos.diagnostics.PosDiag.warn("catalog.quick_add", "owner_approve_exception", error = failure)
                handleUnavailable(LocalServiceProblem.UNAVAILABLE, stage = "ownerApproveException")
            }
        }
        if (launched == null) {
            secret.fill('\u0000')
            localWorking = false
            latestGuard(if (disposed) false else latestHasUnsavedInput, false)
            com.ukkera.pos.diagnostics.PosDiag.warn("catalog.quick_add", "launch_rejected", fields = mapOf("stage" to "ownerApprove"))
        }
        activeJob = launched
    }

    val ready = parentReady && !working
    Surface(
        modifier = Modifier.testTag(PosTestTags.QUICK_ADD_PRODUCT_CARD),
        shape = RoundedCornerShape(16.dp),
        color = SurfaceWhite,
        border = BorderStroke(1.dp, Outline),
        shadowElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Wave17IconHeader(
                glyph = Glyph.BOX,
                title = posText(
                    Res.string.pos_workflow_quick_add_product_title_en,
                    Res.string.pos_workflow_quick_add_product_title_ar,
                ),
                subtitle = posText(
                    Res.string.pos_workflow_quick_add_product_subtitle_en,
                    Res.string.pos_workflow_quick_add_product_subtitle_ar,
                ),
            )

            PosFixedProgressSlot(visible = working)
            if (working) {
                Text(
                    posText(
                        Res.string.pos_workflow_quick_add_saving_en,
                        Res.string.pos_workflow_quick_add_saving_ar,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }

            successNotice?.let {
                Notice(
                    language.text(it),
                    info = true,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            errorProblem?.let {
                Notice(
                    localProblem(it),
                    caution = true,
                    screen = "catalog.quick_add",
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, code = "POS-CAT-017")
            }
            errorNotice?.let {
                val msg = language.text(it)
                val liveMod = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }
                when (errorNoticeCode ?: PosUiNoticeCodes.CAT_INVALID_INITIAL_STOCK) {
                    PosUiNoticeCodes.CAT_INVALID_INITIAL_STOCK ->
                        Notice(msg, caution = true, code = "POS-CAT-016", screen = "catalog.quick_add", modifier = liveMod)
                    PosUiNoticeCodes.CAT_INVALID_PRICE ->
                        Notice(msg, caution = true, code = "POS-CAT-021", screen = "catalog.quick_add", modifier = liveMod)
                    PosUiNoticeCodes.CAT_INVALID_SKU_BARCODE ->
                        Notice(msg, caution = true, code = "POS-CAT-022", screen = "catalog.quick_add", modifier = liveMod)
                    PosUiNoticeCodes.CAT_PENDING_RECOVERY ->
                        Notice(msg, caution = true, code = "POS-CAT-023", screen = "catalog.quick_add", modifier = liveMod)
                    PosUiNoticeCodes.CAT_ACK_PENDING ->
                        Notice(msg, caution = true, code = "POS-CAT-024", screen = "catalog.quick_add", modifier = liveMod)
                    PosUiNoticeCodes.CAT_INITIAL_STOCK_FAILED ->
                        Notice(msg, caution = true, code = "POS-CAT-026", screen = "catalog.quick_add", modifier = liveMod)
                    else ->
                        Notice(msg, caution = true, code = "POS-CAT-025", screen = "catalog.quick_add", modifier = liveMod)
                }
            }
            if (recoveryHandoffActive) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PosPrimaryButton(
                        text = posText(
                            Res.string.pos_w12_b3_open_pending_actions_en,
                            Res.string.pos_w12_b3_open_pending_actions_ar,
                        ),
                        glyph = Glyph.PENDING,
                        onClick = { runtime.openPendingDrawer() },
                        enabled = !working,
                    )
                    PosSecondaryButton(
                        text = posText(
                            Res.string.pos_workflow_quick_add_open_recovery_en,
                            Res.string.pos_workflow_quick_add_open_recovery_ar,
                        ),
                        glyph = Glyph.REFRESH,
                        onClick = {
                            // Keep the Quick Add draft intact while refreshing the Saved Operations panel directly below.
                            onRefreshBlocked?.invoke()
                        },
                        enabled = !working,
                    )
                }
            }

            val awaitingOwnerSign = pendingReview
            if (awaitingOwnerSign != null) {
                HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Wave17IconHeader(
                        glyph = Glyph.SHIELD,
                        title = posText(
                            Res.string.pos_w17_cp_owner_confirm_title_en,
                            Res.string.pos_w17_cp_owner_confirm_title_ar,
                        ),
                        subtitle = posText(
                            Res.string.pos_workflow_quick_add_confirm_owner_en,
                            Res.string.pos_workflow_quick_add_confirm_owner_ar,
                        ),
                    )
                    Wave17ResponsivePair(
                        first = {
                            OutlinedTextField(
                                value = ownerLogin,
                                onValueChange = { if (it.length <= 128) ownerLogin = it },
                                enabled = ready,
                                singleLine = true,
                                label = {
                                    Text(
                                        posText(
                                            Res.string.pos_workflow_quick_add_owner_login_en,
                                            Res.string.pos_workflow_quick_add_owner_login_ar,
                                        ),
                                    )
                                },
                                shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                        second = {
                            PosPasswordField(
                                value = ownerPassword,
                                onValueChange = { if (it.length <= 256) ownerPassword = it },
                                enabled = ready,
                                label = posText(
                                    Res.string.pos_workflow_quick_add_owner_password_en,
                                    Res.string.pos_workflow_quick_add_owner_password_ar,
                                ),
                            )
                        },
                    )
                    val ownerConfirmEnabled = ready && ownerLogin.isNotBlank() && ownerPassword.length in 4..256
                    if (!ownerConfirmEnabled && ready) {
                        Notice(
                            posText(
                                Res.string.pos_workflow_quick_add_owner_confirm_hint_en,
                                Res.string.pos_workflow_quick_add_owner_confirm_hint_ar,
                            ),
                            info = true,
                            code = PosUiNoticeCodes.CAT_OWNER_CONFIRM_REQUIRED,
                            screen = "catalog.quick_add",
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PosPrimaryButton(
                            text = posText(
                                Res.string.pos_workflow_quick_add_confirm_publish_en,
                                Res.string.pos_workflow_quick_add_confirm_publish_ar,
                            ),
                            glyph = Glyph.CHECK,
                            onClick = { confirmWithOwnerPassword(awaitingOwnerSign) },
                            enabled = ownerConfirmEnabled,
                        )
                        PosSecondaryButton(
                            text = posText(Res.string.pos_admin_cancel_en, Res.string.pos_admin_cancel_ar),
                            onClick = {
                                pendingReview = null
                                ownerPassword = ""
                                errorProblem = null
                                errorNotice = null
                            },
                            enabled = ready,
                        )
                    }
                }
            } else {
                // Row 1: English Name + Arabic Name
                Wave17ResponsivePair(
                    first = {
                        OutlinedTextField(
                            value = englishName,
                            onValueChange = { if (it.length <= 160) { englishName = it; nameTouched = true } },
                            enabled = ready,
                            singleLine = true,
                            label = {
                                Text(
                                    posText(
                                        Res.string.pos_admin_product_name_english_en,
                                        Res.string.pos_admin_product_name_english_ar,
                                    ),
                                )
                            },
                            shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    },
                    second = {
                        OutlinedTextField(
                            value = arabicName,
                            onValueChange = { if (it.length <= 160) { arabicName = it; nameTouched = true } },
                            enabled = ready,
                            singleLine = true,
                            label = {
                                Text(
                                    posText(
                                        Res.string.pos_admin_product_name_arabic_optional_en,
                                        Res.string.pos_admin_product_name_arabic_optional_ar,
                                    ),
                                )
                            },
                            shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    },
                )

                // Row 2: Selling Price (currency-formatted PosMoneyField) + Optional SKU Code
                Wave17ResponsivePair(
                    first = {
                        PosMoneyField(
                            value = priceEgp,
                            onValueChange = { if (it.length <= 32) { priceEgp = it; priceTouched = true } },
                            label = posText(
                                Res.string.pos_r2_currency_selling_price_en,
                                Res.string.pos_r2_currency_selling_price_ar,
                                language.currencyLabel(branchCurrency),
                            ),
                            currency = branchCurrency,
                            enabled = ready,
                        )
                    },
                    second = {
                        OutlinedTextField(
                            value = skuCode,
                            onValueChange = { if (it.length <= 96) skuCode = it },
                            enabled = ready,
                            singleLine = true,
                            label = {
                                Text(
                                    posText(
                                        Res.string.pos_workflow_quick_add_sku_optional_en,
                                        Res.string.pos_workflow_quick_add_sku_optional_ar,
                                    ),
                                )
                            },
                            shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    },
                )

                // Row 3: Unit Chips + VAT Chips
                Wave17ResponsivePair(
                    first = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                posText(Res.string.pos_admin_sold_by_unit_en, Res.string.pos_admin_sold_by_unit_ar),
                                style = MaterialTheme.typography.labelMedium,
                                color = Muted,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val serialOnlyCount = stockTracking == LocalCompanyStockTracking.SERIAL
                                fun selectUnit(code: String, dim: UnitDimension, scale: Int) {
                                    baseUnitCode = code
                                    unitDimension = dim
                                    quantityScale = scale
                                    if (packUnitCode.equals(code, ignoreCase = true)) {
                                        packUnitCode = if (code.equals("CASE", ignoreCase = true)) "CARTON" else "CASE"
                                    }
                                }
                                PosChip(
                                    selected = baseUnitCode == "EA" && unitDimension == UnitDimension.COUNT,
                                    enabled = ready,
                                    onClick = { selectUnit("EA", UnitDimension.COUNT, 0) },
                                    label = posText(Res.string.pos_admin_piece_each_en, Res.string.pos_admin_piece_each_ar),
                                )
                                PosChip(
                                    selected = baseUnitCode == "KG" && unitDimension == UnitDimension.MASS,
                                    enabled = ready && !serialOnlyCount,
                                    onClick = { selectUnit("KG", UnitDimension.MASS, 3) },
                                    label = posText(Res.string.pos_admin_kilogram_kg_en, Res.string.pos_admin_kilogram_kg_ar),
                                )
                                PosChip(
                                    selected = baseUnitCode == "G" && unitDimension == UnitDimension.MASS,
                                    enabled = ready && !serialOnlyCount,
                                    onClick = { selectUnit("G", UnitDimension.MASS, 3) },
                                    label = posText(Res.string.pos_w12_b3_unit_gram_en, Res.string.pos_w12_b3_unit_gram_ar),
                                )
                                PosChip(
                                    selected = baseUnitCode == "L" && unitDimension == UnitDimension.VOLUME,
                                    enabled = ready && !serialOnlyCount,
                                    onClick = { selectUnit("L", UnitDimension.VOLUME, 3) },
                                    label = posText(Res.string.pos_admin_liter_l_en, Res.string.pos_admin_liter_l_ar),
                                )
                                PosChip(
                                    selected = baseUnitCode == "ML" && unitDimension == UnitDimension.VOLUME,
                                    enabled = ready && !serialOnlyCount,
                                    onClick = { selectUnit("ML", UnitDimension.VOLUME, 3) },
                                    label = posText(Res.string.pos_w12_b3_unit_ml_en, Res.string.pos_w12_b3_unit_ml_ar),
                                )
                                PosChip(
                                    selected = baseUnitCode == "BOX" && unitDimension == UnitDimension.COUNT,
                                    enabled = ready,
                                    onClick = { selectUnit("BOX", UnitDimension.COUNT, 0) },
                                    label = posText(Res.string.pos_w12_b3_unit_box_en, Res.string.pos_w12_b3_unit_box_ar),
                                )
                                PosChip(
                                    selected = baseUnitCode == "PACK" && unitDimension == UnitDimension.COUNT,
                                    enabled = ready,
                                    onClick = { selectUnit("PACK", UnitDimension.COUNT, 0) },
                                    label = posText(Res.string.pos_w12_b3_unit_pack_en, Res.string.pos_w12_b3_unit_pack_ar),
                                )
                            }
                        }
                    },
                    second = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                posText(Res.string.pos_admin_tax_en, Res.string.pos_admin_tax_ar),
                                style = MaterialTheme.typography.labelMedium,
                                color = Muted,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                PosChip(
                                    selected = taxPercent == "14" && taxInclusion == LocalCompanyPriceTaxInclusion.INCLUDED,
                                    enabled = ready,
                                    onClick = {
                                        taxCategory = "VAT_STANDARD"
                                        taxPercent = "14"
                                        taxInclusion = LocalCompanyPriceTaxInclusion.INCLUDED
                                    },
                                    label = posText(
                                        Res.string.pos_admin_s_14_vat_included_en,
                                        Res.string.pos_admin_s_14_vat_included_ar,
                                    ),
                                )
                                PosChip(
                                    selected = taxPercent == "14" && taxInclusion == LocalCompanyPriceTaxInclusion.EXCLUDED,
                                    enabled = ready,
                                    onClick = {
                                        taxCategory = "VAT_STANDARD"
                                        taxPercent = "14"
                                        taxInclusion = LocalCompanyPriceTaxInclusion.EXCLUDED
                                    },
                                    label = posText(
                                        Res.string.pos_admin_s_14_vat_added_en,
                                        Res.string.pos_admin_s_14_vat_added_ar,
                                    ),
                                )
                                PosChip(
                                    selected = taxPercent == "0" && taxInclusion == LocalCompanyPriceTaxInclusion.INCLUDED,
                                    enabled = ready,
                                    onClick = {
                                        taxCategory = "EXEMPT"
                                        taxPercent = "0"
                                        taxInclusion = LocalCompanyPriceTaxInclusion.INCLUDED
                                    },
                                    label = posText(
                                        Res.string.pos_admin_s_0_tax_exempt_en,
                                        Res.string.pos_admin_s_0_tax_exempt_ar,
                                    ),
                                )
                            }
                        }
                    },
                )

                // Row 4: Barcode + Optional Opening Stock (hidden cleanly for SERIAL and FOOD_OUTPUT SKUs)
                val openingStockSupported = stockTracking != LocalCompanyStockTracking.SERIAL &&
                    productTemplate != CompanySkuTemplate.FOOD_OUTPUT
                if (availableWarehouses.isNotEmpty() && openingStockSupported) {
                    Wave17ResponsivePair(
                        first = {
                            OutlinedTextField(
                                value = barcode,
                                onValueChange = { if (it.length <= 1024) barcode = it },
                                enabled = ready,
                                singleLine = false,
                                minLines = 1,
                                maxLines = 3,
                                label = {
                                    Text(
                                        posText(
                                            Res.string.pos_admin_barcode_optional_en,
                                            Res.string.pos_admin_barcode_optional_ar,
                                        ),
                                    )
                                },
                                supportingText = {
                                    Text(
                                        posText(
                                            Res.string.pos_w12_b3_barcode_hint_en,
                                            Res.string.pos_w12_b3_barcode_hint_ar,
                                        ),
                                    )
                                },
                                shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                        second = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = initialStockQty,
                                    onValueChange = { if (it.length <= 24) initialStockQty = it },
                                    enabled = ready,
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    label = {
                                        Text(
                                            posText(
                                                Res.string.pos_workflow_quick_add_initial_stock_en,
                                                Res.string.pos_workflow_quick_add_initial_stock_ar,
                                            ),
                                        )
                                    },
                                    shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    listOf("10", "50", "100").forEach { preset ->
                                        val isSelected = normalizeLocalNumber(initialStockQty).trim() == preset
                                        PosChip(
                                            selected = isSelected,
                                            enabled = ready,
                                            onClick = { initialStockQty = if (isSelected) "" else preset },
                                            label = language.digits(preset),
                                        )
                                    }
                                }
                            }
                        },
                    )
                    if (stockTracking == LocalCompanyStockTracking.LOT && initialStockQty.isNotBlank()) {
                        Text(
                            posText(
                                Res.string.pos_w19_cat_quick_add_lot_section_en,
                                Res.string.pos_w19_cat_quick_add_lot_section_ar,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = Muted,
                        )
                        if (requiresExpiry) {
                            Wave17ResponsivePair(
                                first = {
                                    OutlinedTextField(
                                        value = openingLotCode,
                                        onValueChange = { if (it.length <= 64) { openingLotCode = it; errorNotice = null } },
                                        enabled = ready,
                                        singleLine = true,
                                        label = {
                                            Text(
                                                posText(
                                                    Res.string.pos_w19_stock_lot_number_en,
                                                    Res.string.pos_w19_stock_lot_number_ar,
                                                ),
                                            )
                                        },
                                        placeholder = {
                                            Text(
                                                posText(
                                                    Res.string.pos_w19_stock_lot_number_hint_en,
                                                    Res.string.pos_w19_stock_lot_number_hint_ar,
                                                ),
                                                color = LocalUkkeraTokens.current.text.muted,
                                            )
                                        },
                                        shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                },
                                second = {
                                    PosDatePickerField(
                                        valueIso = openingExpiryDateIso,
                                        onValueChange = { openingExpiryDateIso = it; errorNotice = null },
                                        label = posText(
                                            Res.string.pos_w19_stock_expiry_date_en,
                                            Res.string.pos_w19_stock_expiry_date_ar,
                                        ),
                                        placeholder = posText(
                                            Res.string.pos_w19_stock_expiry_placeholder_en,
                                            Res.string.pos_w19_stock_expiry_placeholder_ar,
                                        ),
                                        enabled = ready,
                                        clearable = true,
                                    )
                                },
                            )
                        } else {
                            OutlinedTextField(
                                value = openingLotCode,
                                onValueChange = { if (it.length <= 64) { openingLotCode = it; errorNotice = null } },
                                enabled = ready,
                                singleLine = true,
                                label = {
                                    Text(
                                        posText(
                                            Res.string.pos_w19_stock_lot_number_en,
                                            Res.string.pos_w19_stock_lot_number_ar,
                                        ),
                                    )
                                },
                                placeholder = {
                                    Text(
                                        posText(
                                            Res.string.pos_w19_stock_lot_number_hint_en,
                                            Res.string.pos_w19_stock_lot_number_hint_ar,
                                        ),
                                        color = LocalUkkeraTokens.current.text.muted,
                                    )
                                },
                                shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    if (availableWarehouses.size > 1) {
                        Text(
                            posText(
                                Res.string.pos_workflow_quick_add_warehouse_label_en,
                                Res.string.pos_workflow_quick_add_warehouse_label_ar,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = Muted,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            availableWarehouses.forEach { warehouse ->
                                val rawLabel = language.text(warehouse.title)
                                PosChip(
                                    selected = selectedWarehouseRef?.id == warehouse.reference.id,
                                    enabled = ready,
                                    onClick = { selectedWarehouseRef = warehouse.reference },
                                    label = sanitizeDisplayTitle(rawLabel, rawLabel),
                                )
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = barcode,
                        onValueChange = { if (it.length <= 1024) barcode = it },
                        enabled = ready,
                        singleLine = false,
                        minLines = 1,
                        maxLines = 3,
                        label = {
                            Text(
                                posText(
                                    Res.string.pos_admin_barcode_optional_en,
                                    Res.string.pos_admin_barcode_optional_ar,
                                ),
                            )
                        },
                        supportingText = {
                            Text(
                                posText(
                                    Res.string.pos_w12_b3_barcode_hint_en,
                                    Res.string.pos_w12_b3_barcode_hint_ar,
                                ),
                            )
                        },
                        shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (productTemplate == CompanySkuTemplate.RETAIL) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .touchTarget()
                            .toggleable(
                                value = canPurchase,
                                enabled = ready,
                                role = Role.Checkbox,
                                onValueChange = { canPurchase = it },
                            )
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Checkbox(checked = canPurchase, onCheckedChange = null, enabled = ready)
                        Text(
                            posText(
                                Res.string.pos_workflow_quick_add_can_purchase_en,
                                Res.string.pos_workflow_quick_add_can_purchase_ar,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                        )
                    }
                }

                ExpandableDetailsSection(
                    title = posText(
                        Res.string.pos_w12_b3_more_options_title_en,
                        Res.string.pos_w12_b3_more_options_title_ar,
                    ),
                    subtitle = posText(
                        Res.string.pos_w12_b3_more_options_subtitle_en,
                        Res.string.pos_w12_b3_more_options_subtitle_ar,
                    ),
                    initiallyExpanded = false,
                ) {
                    if (foodWorkflowEnabled || productTemplate != CompanySkuTemplate.RETAIL) {
                        Text(
                            posText(
                                Res.string.pos_w12_b3_product_type_label_en,
                                Res.string.pos_w12_b3_product_type_label_ar,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = Muted,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PosChip(
                                selected = productTemplate == CompanySkuTemplate.RETAIL,
                                enabled = ready,
                                onClick = { productTemplate = CompanySkuTemplate.RETAIL },
                                label = posText(
                                    Res.string.pos_w12_b3_product_type_retail_en,
                                    Res.string.pos_w12_b3_product_type_retail_ar,
                                ),
                            )
                            if (foodWorkflowEnabled || productTemplate == CompanySkuTemplate.INGREDIENT) {
                                PosChip(
                                    selected = productTemplate == CompanySkuTemplate.INGREDIENT,
                                    enabled = ready,
                                    onClick = {
                                        productTemplate = CompanySkuTemplate.INGREDIENT
                                        canPurchase = true
                                        if (stockTracking == LocalCompanyStockTracking.SERIAL) {
                                            stockTracking = LocalCompanyStockTracking.QUANTITY
                                            lotAutoSelectedByExpiry = false
                                        }
                                    },
                                    label = posText(
                                        Res.string.pos_w12_b3_product_type_ingredient_en,
                                        Res.string.pos_w12_b3_product_type_ingredient_ar,
                                    ),
                                )
                            }
                            if (foodWorkflowEnabled || productTemplate == CompanySkuTemplate.FOOD_OUTPUT) {
                                PosChip(
                                    selected = productTemplate == CompanySkuTemplate.FOOD_OUTPUT,
                                    enabled = ready,
                                    onClick = {
                                        productTemplate = CompanySkuTemplate.FOOD_OUTPUT
                                        canPurchase = false
                                        stockTracking = LocalCompanyStockTracking.QUANTITY
                                        requiresExpiry = false
                                        lotAutoSelectedByExpiry = false
                                    },
                                    label = posText(
                                        Res.string.pos_w12_b3_product_type_dish_en,
                                        Res.string.pos_w12_b3_product_type_dish_ar,
                                    ),
                                )
                            }
                        }
                    }

                    Text(
                        posText(
                            Res.string.pos_w12_b3_tracking_label_en,
                            Res.string.pos_w12_b3_tracking_label_ar,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = Muted,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PosChip(
                            selected = stockTracking == LocalCompanyStockTracking.QUANTITY,
                            enabled = ready,
                            onClick = {
                                stockTracking = LocalCompanyStockTracking.QUANTITY
                                requiresExpiry = false
                                lotAutoSelectedByExpiry = false
                            },
                            label = posText(
                                Res.string.pos_w12_b3_tracking_qty_en,
                                Res.string.pos_w12_b3_tracking_qty_ar,
                            ),
                        )
                        PosChip(
                            selected = stockTracking == LocalCompanyStockTracking.LOT,
                            enabled = ready && productTemplate != CompanySkuTemplate.FOOD_OUTPUT,
                            onClick = {
                                stockTracking = LocalCompanyStockTracking.LOT
                                lotAutoSelectedByExpiry = false
                            },
                            label = posText(
                                Res.string.pos_w12_b3_tracking_lot_en,
                                Res.string.pos_w12_b3_tracking_lot_ar,
                            ),
                        )
                        PosChip(
                            selected = stockTracking == LocalCompanyStockTracking.SERIAL,
                            enabled = ready && productTemplate == CompanySkuTemplate.RETAIL,
                            onClick = {
                                stockTracking = LocalCompanyStockTracking.SERIAL
                                requiresExpiry = false
                                lotAutoSelectedByExpiry = false
                                if (unitDimension != UnitDimension.COUNT) {
                                    baseUnitCode = "EA"
                                    unitDimension = UnitDimension.COUNT
                                    quantityScale = 0
                                }
                            },
                            label = posText(
                                Res.string.pos_w12_b3_tracking_serial_en,
                                Res.string.pos_w12_b3_tracking_serial_ar,
                            ),
                        )
                    }

                    val expirySwitchEnabled = ready && productTemplate != CompanySkuTemplate.FOOD_OUTPUT
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .touchTarget()
                            .toggleable(
                                value = requiresExpiry,
                                enabled = expirySwitchEnabled,
                                role = Role.Switch,
                                onValueChange = { enabledExpiry ->
                                    val next = applyQuickAddExpiryToggle(
                                        currentTracking = stockTracking,
                                        currentAutoSelected = lotAutoSelectedByExpiry,
                                        enabledExpiry = enabledExpiry,
                                    )
                                    stockTracking = next.tracking
                                    requiresExpiry = next.requiresExpiry
                                    lotAutoSelectedByExpiry = next.lotAutoSelectedByExpiry
                                    if (!next.requiresExpiry) {
                                        openingExpiryDateIso = null
                                    }
                                },
                            )
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            posText(
                                Res.string.pos_w12_b3_track_expiry_en,
                                Res.string.pos_w12_b3_track_expiry_ar,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = requiresExpiry,
                            onCheckedChange = null,
                            enabled = expirySwitchEnabled,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .touchTarget()
                            .toggleable(
                                value = packEnabled,
                                enabled = ready,
                                role = Role.Switch,
                                onValueChange = { enabledPack ->
                                    packEnabled = enabledPack
                                    if (enabledPack && packUnitCode.equals(baseUnitCode, ignoreCase = true)) {
                                        packUnitCode = if (baseUnitCode.equals("CASE", ignoreCase = true)) "CARTON" else "CASE"
                                    }
                                },
                            )
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            posText(
                                Res.string.pos_w12_b3_pack_toggle_en,
                                Res.string.pos_w12_b3_pack_toggle_ar,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = packEnabled,
                            onCheckedChange = null,
                            enabled = ready,
                        )
                    }

                    if (packEnabled) {
                        PosQuantityStepper(
                            value = unitsPerPack,
                            onValueChange = { unitsPerPack = it },
                            label = posText(
                                Res.string.pos_w12_b3_units_per_pack_en,
                                Res.string.pos_w12_b3_units_per_pack_ar,
                            ),
                            min = 2,
                            max = 10_000,
                            enabled = ready,
                            quickPresets = listOf(6, 12, 24),
                        )
                        Text(
                            posText(
                                Res.string.pos_w12_b3_pack_unit_label_en,
                                Res.string.pos_w12_b3_pack_unit_label_ar,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = Muted,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                "PACK" to (Res.string.pos_w12_b3_pack_unit_pack_en to Res.string.pos_w12_b3_pack_unit_pack_ar),
                                "BOX" to (Res.string.pos_w12_b3_pack_unit_box_en to Res.string.pos_w12_b3_pack_unit_box_ar),
                                "CASE" to (Res.string.pos_w12_b3_pack_unit_case_en to Res.string.pos_w12_b3_pack_unit_case_ar),
                                "CARTON" to (Res.string.pos_w12_b3_pack_unit_carton_en to Res.string.pos_w12_b3_pack_unit_carton_ar),
                            ).forEach { (code, resPair) ->
                                PosChip(
                                    selected = packUnitCode == code,
                                    enabled = ready && !baseUnitCode.equals(code, ignoreCase = true),
                                    onClick = { packUnitCode = code },
                                    label = posText(resPair.first, resPair.second),
                                )
                            }
                        }
                    }
                }

                val hasName = remember(englishName, arabicName) { englishName.isNotBlank() || arabicName.isNotBlank() }
                val priceValid = remember(priceEgp) { isValidQuickPrice(priceEgp) }
                val skuValid = remember(skuCode) { isValidQuickSkuCode(skuCode) }
                val barcodeValid = remember(barcode) { isValidQuickBarcodes(barcode) }
                val canSubmit = ready && mayStartNew && !recoveryHandoffActive && hasName && priceValid && skuValid && barcodeValid

                // Show an explicit, plain-language reason + short code whenever Save Product is blocked.
                val loadingOnlyBlocker = (working || blockedByWorking) && !blockedByAttachment && !blockedByRecovery && !recoveryHandoffActive
                val systemBlocker: Pair<String, String>? = when {
                    working || blockedByWorking -> PosUiNoticeCodes.CAT_LOADING_BUSY to posText(
                        Res.string.pos_workflow_quick_add_blocked_loading_en,
                        Res.string.pos_workflow_quick_add_blocked_loading_ar,
                    )
                    blockedByAttachment -> PosUiNoticeCodes.CAT_SESSION_REVIEW_REQUIRED to posText(
                        Res.string.pos_workflow_quick_add_blocked_session_en,
                        Res.string.pos_workflow_quick_add_blocked_session_ar,
                    )
                    blockedByRecovery || recoveryHandoffActive -> PosUiNoticeCodes.CAT_PENDING_ACTION_BLOCKS to posText(
                        Res.string.pos_workflow_quick_add_blocked_pending_en,
                        Res.string.pos_workflow_quick_add_blocked_pending_ar,
                    )
                    !parentReady -> PosUiNoticeCodes.CAT_OTHER_FORM_OPEN to posText(
                        Res.string.pos_workflow_quick_add_blocked_other_form_en,
                        Res.string.pos_workflow_quick_add_blocked_other_form_ar,
                    )
                    !mayStartNew -> PosUiNoticeCodes.CAT_PENDING_ACTION_BLOCKS to posText(
                        Res.string.pos_workflow_quick_add_blocked_pending_en,
                        Res.string.pos_workflow_quick_add_blocked_pending_ar,
                    )
                    else -> null
                }
                val fieldBlocker: Pair<String, String>? = if (systemBlocker == null) {
                    when {
                        !skuValid || !barcodeValid -> PosUiNoticeCodes.CAT_INVALID_SKU_BARCODE to posText(
                            Res.string.pos_workflow_quick_add_invalid_sku_barcode_en,
                            Res.string.pos_workflow_quick_add_invalid_sku_barcode_ar,
                        )
                        !hasName && (nameTouched || priceEgp.isNotBlank()) -> PosUiNoticeCodes.CAT_MISSING_NAME to posText(
                            Res.string.pos_workflow_quick_add_missing_name_en,
                            Res.string.pos_workflow_quick_add_missing_name_ar,
                        )
                        (priceTouched || priceEgp.isNotBlank()) && !priceValid -> PosUiNoticeCodes.CAT_INVALID_PRICE to posText(
                            Res.string.pos_workflow_quick_add_invalid_price_en,
                            Res.string.pos_workflow_quick_add_invalid_price_ar,
                        )
                        else -> null
                    }
                } else null

                // Only log genuine unexpected system blockers (never routine initial open,
                // in-flight Save/loading, or incomplete typing before the user edits a field).
                LaunchedEffect(systemBlocker?.first, loadingOnlyBlocker, canSubmit) {
                    if (!canSubmit && systemBlocker != null && !loadingOnlyBlocker) {
                        PosUiNoticeCodes.logDisabledBlocker(
                            screen = "catalog.quick_add",
                            action = "save_product",
                            codes = listOf(systemBlocker.first),
                            details = mapOf(
                                "ready" to ready.toString(),
                                "mayStartNew" to mayStartNew.toString(),
                                "hasName" to hasName.toString(),
                                "priceValid" to priceValid.toString(),
                                "skuValid" to skuValid.toString(),
                                "barcodeValid" to barcodeValid.toString(),
                                "blockedByWorking" to blockedByWorking.toString(),
                                "blockedByRecovery" to blockedByRecovery.toString(),
                                "blockedByAttachment" to blockedByAttachment.toString(),
                                "recoveryHandoff" to recoveryHandoffActive.toString(),
                            ),
                        )
                    }
                }

                if (systemBlocker != null && !loadingOnlyBlocker) {
                    Notice(
                        text = systemBlocker.second,
                        caution = true,
                        code = "POS-CAT-015",
                        screen = "catalog.quick_add",
                    )
                    if ((blockedByRecovery || recoveryHandoffActive || !mayStartNew) && onRefreshBlocked != null) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PosPrimaryButton(
                                text = posText(
                                    Res.string.pos_w12_b3_open_pending_actions_en,
                                    Res.string.pos_w12_b3_open_pending_actions_ar,
                                ),
                                glyph = Glyph.PENDING,
                                onClick = { runtime.openPendingDrawer() },
                                enabled = !working,
                            )
                            PosSecondaryButton(
                                text = posText(Res.string.pos_workflow_retry_en, Res.string.pos_workflow_retry_ar),
                                glyph = Glyph.REFRESH,
                                onClick = onRefreshBlocked,
                                enabled = !working,
                            )
                        }
                    }
                } else if (fieldBlocker != null) {
                    Notice(
                        text = fieldBlocker.second,
                        info = true,
                        code = fieldBlocker.first,
                        screen = "catalog.quick_add",
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PosPrimaryButton(
                        text = posText(
                            Res.string.pos_workflow_quick_add_save_btn_en,
                            Res.string.pos_workflow_quick_add_save_btn_ar,
                        ),
                        glyph = Glyph.CHECK,
                        onClick = ::startSaveProduct,
                        enabled = canSubmit,
                        modifier = Modifier.testTag(PosTestTags.QUICK_ADD_PRODUCT_SUBMIT_BUTTON),
                    )
                    PosSecondaryButton(
                        text = posText(Res.string.pos_admin_cancel_en, Res.string.pos_admin_cancel_ar),
                        onClick = onClose,
                        enabled = ready,
                    )
                }
            }
        }
    }
}

