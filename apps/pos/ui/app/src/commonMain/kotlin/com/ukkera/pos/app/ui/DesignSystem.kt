package com.ukkera.pos.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.Money

// Commercial POS Color System (neutral canvas, crisp elevated white surfaces, deep slate/emerald brand)
public val CanvasBg: Color = Color(0xFFF5F7FA)
internal val Paper: Color = CanvasBg
public val SurfaceWhite: Color = Color(0xFFFFFFFF)
internal val SurfaceSubtle: Color = Color(0xFFF1F5F9)
public val Forest: Color = Color(0xFF102A2A)
public val PrimaryEmerald: Color = Color(0xFF047857)
internal val PrimaryPressed: Color = Color(0xFF065F46)
internal val Mint: Color = Color(0xFFD1FAE5)
internal val OnMint: Color = Color(0xFF064E3B)
internal val TextPrimary: Color = Color(0xFF0F172A)
internal val Muted: Color = Color(0xFF475569)
internal val Outline: Color = Color(0xFFE2E8F0)
internal val InputOutline: Color = Color(0xFF64748B)
internal val AmberSurface: Color = Color(0xFFFEF3C7)
internal val AmberText: Color = Color(0xFF92400E)
internal val AmberBorder: Color = Color(0xFFFDE68A)
internal val ErrorSurface: Color = Color(0xFFFEE2E2)
internal val ErrorText: Color = Color(0xFFB91C1C)
internal val ErrorBorder: Color = Color(0xFFFECACA)
internal val InfoSurface: Color = Color(0xFFDBEAFE)
internal val InfoText: Color = Color(0xFF1E40AF)
internal val InfoBorder: Color = Color(0xFFBFDBFE)

// Every Material 3 role is explicitly bound to the Ukkera commercial palette — zero inherited purple/lavender.
private val PosColorScheme = lightColorScheme(
    primary = PrimaryEmerald,
    onPrimary = Color.White,
    primaryContainer = Mint,
    onPrimaryContainer = OnMint,
    secondary = Color(0xFF334155),
    onSecondary = Color.White,
    secondaryContainer = Mint,
    onSecondaryContainer = OnMint,
    tertiary = Color(0xFF0F766E),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCCFBF1),
    onTertiaryContainer = Color(0xFF134E4A),
    background = CanvasBg,
    onBackground = TextPrimary,
    surface = SurfaceWhite,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceSubtle,
    onSurfaceVariant = Muted,
    surfaceTint = Color.Transparent,
    inverseSurface = Forest,
    inverseOnSurface = Color.White,
    inversePrimary = Color(0xFF6EE7B7),
    outline = InputOutline,
    outlineVariant = Outline,
    error = ErrorText,
    onError = Color.White,
    errorContainer = ErrorSurface,
    onErrorContainer = Color(0xFF7F1D1D),
    surfaceBright = SurfaceWhite,
    surfaceDim = Color(0xFFE2E8F0),
    surfaceContainerLowest = SurfaceWhite,
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = SurfaceSubtle,
    surfaceContainerHigh = Color(0xFFE2E8F0),
    surfaceContainerHighest = Mint,
)

private val PosEnglishTypography = Typography(
    displaySmall = TextStyle(fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
    headlineLarge = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold),
    headlineMedium = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold),
    headlineSmall = TextStyle(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 19.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
)

// Generous line heights prevent Arabic diacritic/descender clipping across Linux, Windows, macOS, Android, and iOS.
private val PosArabicTypography = Typography(
    displaySmall = TextStyle(fontSize = 32.sp, lineHeight = 48.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
    headlineLarge = TextStyle(fontSize = 28.sp, lineHeight = 42.sp, fontWeight = FontWeight.SemiBold),
    headlineMedium = TextStyle(fontSize = 24.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold),
    headlineSmall = TextStyle(fontSize = 20.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 19.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 28.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 25.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
)

private val PosShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

@Composable
public fun PosTheme(content: @Composable () -> Unit) {
    val typography = if (LocalAppLanguage.current == AppLanguage.ARABIC) PosArabicTypography else PosEnglishTypography
    MaterialTheme(
        colorScheme = PosColorScheme,
        typography = typography,
        shapes = PosShapes,
        content = content,
    )
}

@Composable
internal fun SectionHeading(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium,
            color = TextPrimary,
            modifier = Modifier.semantics { heading() },
        )
        if (!subtitle.isNullOrBlank()) {
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Muted)
        }
    }
}

/** Proportional heading for use inside cards so card titles never dominate or wrap excessively. */
@Composable
internal fun CardHeading(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
            modifier = Modifier.semantics { heading() },
        )
        if (!subtitle.isNullOrBlank()) {
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Muted)
        }
    }
}

/** Elevated crisp white commercial POS card container. */
@Composable
internal fun PosCard(
    modifier: Modifier = Modifier,
    subtle: Boolean = false,
    padding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = if (subtle) SurfaceSubtle else SurfaceWhite,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Outline),
        shadowElevation = if (subtle) 0.dp else 1.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(padding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
internal fun StatusPill(
    text: String,
    caution: Boolean = false,
    error: Boolean = false,
    info: Boolean = false,
) {
    val (bg, fg) = when {
        error -> ErrorSurface to ErrorText
        caution -> AmberSurface to AmberText
        info -> InfoSurface to InfoText
        else -> Mint to OnMint
    }
    Surface(color = bg, shape = RoundedCornerShape(999.dp)) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal data class HumanizedStatus(
    val label: String,
    val caution: Boolean = false,
    val error: Boolean = false,
    val info: Boolean = false,
)

/**
 * Translates raw machine/audit status codes (e.g., OUTCOME_UNKNOWN, SUBMITTED_VARIANCE, LOW_STOCK,
 * AWAITING_INSPECTION) into clear, commercial EN/AR labels with accurate semantic severity so
 * unresolved payments and stock alerts never masquerade as green success badges.
 */
internal fun humanizeRecordStatus(raw: String, language: AppLanguage): HumanizedStatus {
    val trimmed = raw.trim()
    val norm = trimmed.uppercase()
    val arabic = language == AppLanguage.ARABIC
    return when {
        norm == "OUTCOME_UNKNOWN" || norm == "PAYMENT_OUTCOME_UNKNOWN" || norm == "UNKNOWN" -> HumanizedStatus(
            label = if (arabic) "نتيجة الدفع غير معروفة" else "Payment outcome unknown",
            error = true,
        )
        norm == "SUBMITTED_VARIANCE" || norm == "OPEN_VARIANCE" || norm == "VARIANCE_AWAITING_REVIEW" -> HumanizedStatus(
            label = if (arabic) "فرق بانتظار المراجعة" else "Variance awaiting review",
            caution = true,
        )
        norm == "AWAITING_INSPECTION" || norm == "PENDING_INSPECTION" -> HumanizedStatus(
            label = if (arabic) "بانتظار الفحص" else "Awaiting inspection",
            caution = true,
        )
        norm == "LOW_STOCK" || norm == "REORDER_NEEDED" -> HumanizedStatus(
            label = if (arabic) "مخزون منخفض" else "Low stock",
            caution = true,
        )
        norm == "OUT_OF_STOCK" || norm == "DEPLETED" -> HumanizedStatus(
            label = if (arabic) "نفد المخزون" else "Out of stock",
            error = true,
        )
        norm == "IN_STOCK" || norm == "AVAILABLE" -> HumanizedStatus(
            label = if (arabic) "متوفر" else "In stock",
        )
        norm == "QUALIFIED" || norm == "ELIGIBLE" -> HumanizedStatus(
            label = if (arabic) "مؤهل للاسترداد" else "Eligible for return",
        )
        norm == "PARTIALLY_RECEIVED" || norm == "PARTIAL" -> HumanizedStatus(
            label = if (arabic) "استلام جزئي" else "Partially received",
            caution = true,
        )
        norm == "PENDING" || norm == "PENDING_APPROVAL" || norm == "AWAITING_REVIEW" || norm == "QUEUED" -> HumanizedStatus(
            label = if (arabic) "قيد الانتظار" else trimmed.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
            caution = true,
        )
        norm == "PREPARING" || norm == "IN_PROGRESS" -> HumanizedStatus(
            label = if (arabic) "قيد التحضير" else "Preparing",
            info = true,
        )
        norm == "READY" || norm == "READY_FOR_PICKUP" -> HumanizedStatus(
            label = if (arabic) "جاهز" else "Ready",
        )
        norm == "DRAFT" -> HumanizedStatus(
            label = if (arabic) "مسودة" else "Draft",
            info = true,
        )
        norm == "FAILED" || norm == "REJECTED" || norm == "DENIED" || norm == "CANCELLED" || norm == "VOIDED" || norm == "REVOKED" || norm == "SUSPENDED" || norm == "BLOCKED" -> HumanizedStatus(
            label = if (arabic) trimmed else trimmed.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
            error = true,
        )
        norm.contains("UNKNOWN") || norm.contains("ERROR") || norm.contains("FAIL") || norm.contains("REJECT") || norm.contains("DENIED") || norm.contains("DISPUTE") -> HumanizedStatus(
            label = if (arabic) trimmed else trimmed.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
            error = true,
        )
        norm.contains("VARIANCE") || norm.contains("WARN") || norm.contains("HOLD") || norm.contains("LOW") || norm.contains("AWAITING") || norm.contains("PENDING") || norm.contains("UNRESOLVED") -> HumanizedStatus(
            label = if (arabic) trimmed else trimmed.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
            caution = true,
        )
        norm.contains('_') && trimmed == norm -> HumanizedStatus(
            label = trimmed.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
        )
        else -> HumanizedStatus(label = trimmed)
    }
}

private val RTL_IDENTIFIER_REGEX = Regex("(?<![\\u2066\\u2067\\u2068])(?:#[A-Za-z0-9][A-Za-z0-9._-]*|UKK1-[A-Za-z0-9._…-]*)(?![\\u2069A-Za-z0-9._-])")

/**
 * Isolates code/record identifiers (such as `#1042`, `#S-1038`, `#C-884`, `#RC-19`, `#DEL-88`,
 * `#18`, `UKK1-…`) in LTR isolate spans so RTL Arabic sentences never flip `#S-1038` into `-1038S#`.
 */
internal fun isolateIdentifiersInRtl(text: String, language: AppLanguage): String {
    if (language != AppLanguage.ARABIC || text.isEmpty()) return text
    return RTL_IDENTIFIER_REGEX.replace(text) { m -> "\u2066${m.value}\u2069" }
}

private fun groupIntegerDigits(digits: String, separator: Char): String {
    if (digits.length <= 3) return digits
    val sb = StringBuilder(digits.length + digits.length / 3)
    val firstGroup = digits.length % 3
    if (firstGroup > 0) {
        sb.append(digits, 0, firstGroup)
        if (firstGroup < digits.length) sb.append(separator)
    }
    var i = firstGroup
    while (i < digits.length) {
        if (i > firstGroup) sb.append(separator)
        sb.append(digits, i, minOf(i + 3, digits.length))
        i += 3
    }
    return sb.toString()
}

/** Formats [Money] with locale-consistent thousands grouping, decimal mark, and bidi isolation. */
internal fun formatMoneyGrouped(value: Money, language: AppLanguage): String {
    val decimals = value.currency.fractionDigits
    val signed = value.minor.toString()
    val negative = value.minor < 0L
    val rawMagnitude = signed.removePrefix("-")
    val groupSep = if (language == AppLanguage.ARABIC) '٬' else ','
    val decSep = if (language == AppLanguage.ARABIC) '٫' else '.'
    val amount = if (decimals <= 0) {
        (if (negative) "-" else "") + groupIntegerDigits(rawMagnitude, groupSep)
    } else {
        val padded = rawMagnitude.padStart(decimals + 1, '0')
        val whole = groupIntegerDigits(padded.dropLast(decimals), groupSep)
        val frac = padded.takeLast(decimals)
        (if (negative) "-" else "") + whole + decSep + frac
    }
    val currencyLabel = language.currencyLabel(value.currency)
    return "\u2066${language.digits(amount)}\u2069\u00A0$currencyLabel"
}

/** True when [text] was produced by [formatMoneyGrouped] (LRI-isolated amount + NBSP + currency). */
internal fun isFormattedGroupedMoney(text: String): Boolean =
    text.startsWith("\u2066") &&
        (text.endsWith("\u2069\u00A0EGP") || text.endsWith("\u2069\u00A0ج.م"))

private val RAW_MONEY_REGEX = Regex(
    "^\\s*(?:(EGP|ج\\.م)\\s+)?([+-]?[0-9٠-٩,٬]+(?:[\\.٫][0-9٠-٩]{1,2})?)(?:\\s+(EGP|ج\\.م))?\\s*$"
)

/**
 * Normalizes raw monetary text strings (e.g., `"-25.00 EGP"`, `"1,500.00 ج.م"`, `"165.00 ج.م"`)
 * into the shared grouped locale currency format so Arabic and English screens never mix numeral
 * systems or reverse minus signs. Non-monetary values are returned unchanged (with RTL identifier isolation).
 */
internal fun formatLocalizedMoneyText(raw: String, language: AppLanguage): String {
    val cleaned = raw.replace("\u2066", "").replace("\u2069", "").trim()
    val match = RAW_MONEY_REGEX.matchEntire(cleaned) ?: return isolateIdentifiersInRtl(raw, language)
    val hasCurrency = match.groupValues[1].isNotEmpty() || match.groupValues[3].isNotEmpty()
    if (!hasCurrency) return isolateIdentifiersInRtl(raw, language)
    val asciiNum = match.groupValues[2]
        .map { ch ->
            when (ch) {
                in '٠'..'٩' -> ('0'.code + (ch.code - '٠'.code)).toChar()
                '٫' -> '.'
                '٬', ',' -> '\u0000'
                else -> ch
            }
        }
        .filter { it != '\u0000' }
        .joinToString("")
    val neg = asciiNum.startsWith("-")
    val unsigned = asciiNum.removePrefix("-").removePrefix("+")
    val parts = unsigned.split('.')
    if (parts.size > 2) return isolateIdentifiersInRtl(raw, language)
    val whole = parts[0].toLongOrNull() ?: return isolateIdentifiersInRtl(raw, language)
    if (whole > (Long.MAX_VALUE / 100L) - 1L) return isolateIdentifiersInRtl(raw, language)
    val frac = if (parts.size == 2) parts[1].padEnd(2, '0').take(2).toLongOrNull() ?: return isolateIdentifiersInRtl(raw, language) else 0L
    val minor = (whole * 100L + frac).let { if (neg) -it else it }
    return formatMoneyGrouped(Money(Currency.EGP, minor), language)
}

@Composable
internal fun Notice(
    text: String,
    modifier: Modifier = Modifier,
    caution: Boolean = false,
    error: Boolean = false,
    info: Boolean = false,
) {
    val (bg, border, fg, glyph) = when {
        error -> Quad(ErrorSurface, ErrorBorder, ErrorText, Glyph.WARNING)
        caution -> Quad(AmberSurface, AmberBorder, AmberText, Glyph.WARNING)
        info -> Quad(InfoSurface, InfoBorder, InfoText, Glyph.INFO)
        else -> Quad(Color(0xFFECFDF5), Color(0xFFA7F3D0), OnMint, Glyph.INFO)
    }
    Surface(
        modifier.fillMaxWidth(),
        color = bg,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, border),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            PosIcon(glyph, tint = fg, modifier = Modifier.padding(top = 1.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = fg)
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

/**
 * Progressive-disclosure panel that keeps technical IDs, digests, recovery lookups, and advanced
 * controls cleanly out of everyday cashier/manager screens while staying 1-tap accessible.
 */
@Composable
internal fun ExpandableDetailsSection(
    title: String,
    subtitle: String? = null,
    initiallyExpanded: Boolean = false,
    tag: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by remember(title, initiallyExpanded) { mutableStateOf(initiallyExpanded) }
    val headerModifier = Modifier
        .fillMaxWidth()
        .touchTarget()
        .let { if (tag != null) it.testTag(tag) else it }
        .clickable(role = Role.Button) { expanded = !expanded }
        .padding(horizontal = 16.dp, vertical = 12.dp)
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = SurfaceWhite,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Outline),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = headerModifier,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    if (!subtitle.isNullOrBlank()) {
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }
                PosIcon(
                    if (expanded) Glyph.CHEVRON_DOWN else Glyph.CHEVRON_RIGHT,
                    tint = Muted,
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = Outline)
                    Column(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        content = content,
                    )
                }
            }
        }
    }
}

/** Crisp dashboard stat card for Cash Drawer, Reports, Inventory, and Overview headers. */
@Composable
internal fun KpiMetricTile(
    label: String,
    value: String,
    caption: String? = null,
    accent: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = if (accent) Color(0xFFECFDF5) else SurfaceWhite,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (accent) Color(0xFFA7F3D0) else Outline),
    ) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = if (accent) OnMint else Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                value,
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                color = if (accent) OnMint else TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!caption.isNullOrBlank()) {
                Text(
                    caption,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (accent) PrimaryEmerald else Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Clean commercial empty state with icon badge, clear headline, and optional CTA. */
@Composable
internal fun PosEmptyState(
    glyph: Glyph,
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = SurfaceWhite,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Outline),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(color = SurfaceSubtle, shape = CircleShape) {
                PosIcon(glyph, tint = Muted, modifier = Modifier.padding(14.dp).size(26.dp))
            }
            Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary, textAlign = TextAlign.Center)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Muted, textAlign = TextAlign.Center)
            }
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                Spacer(Modifier.height(4.dp))
                OutlinedButton(
                    onClick = onAction,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

/** Horizontal numbered wizard stepper for guided onboarding & setup flows. */
@Composable
internal fun PosWizardStepper(
    steps: List<String>,
    currentStepIndex: Int,
    modifier: Modifier = Modifier,
) {
    val language = LocalAppLanguage.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = SurfaceWhite,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Outline),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            steps.forEachIndexed { idx, label ->
                val done = idx < currentStepIndex
                val active = idx == currentStepIndex
                Row(
                    modifier = if (active) Modifier.weight(1f) else Modifier,
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .background(
                                color = when {
                                    done || active -> PrimaryEmerald
                                    else -> SurfaceSubtle
                                },
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (done) {
                            PosIcon(Glyph.CHECK, tint = Color.White, modifier = Modifier.size(14.dp))
                        } else {
                            Text(
                                language.digits((idx + 1).toString()),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) Color.White else Muted,
                            )
                        }
                    }
                    if (active) Text(
                        label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active || done) TextPrimary else Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Brand-styled emerald filter chip (zero lavender, crisp border, 48dp touch target). */
@Composable
internal fun posFilterChipColors() = FilterChipDefaults.filterChipColors(
    containerColor = SurfaceWhite,
    labelColor = TextPrimary,
    iconColor = Muted,
    selectedContainerColor = Mint,
    selectedLabelColor = OnMint,
    selectedLeadingIconColor = OnMint,
    disabledContainerColor = SurfaceSubtle,
    disabledLabelColor = Muted,
)

@Composable
internal fun PosChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingGlyph: Glyph? = null,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        colors = posFilterChipColors(),
        border = FilterChipDefaults.filterChipBorder(
            enabled = enabled,
            selected = selected,
            borderColor = Outline,
            selectedBorderColor = PrimaryEmerald,
            borderWidth = 1.dp,
            selectedBorderWidth = 1.5.dp,
        ),
        leadingIcon = leadingGlyph?.let { g ->
            { PosIcon(g, tint = if (selected) OnMint else Muted, modifier = Modifier.size(18.dp)) }
        },
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = modifier.touchTarget(),
    )
}

@Composable
internal fun PosPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    glyph: Glyph? = null,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = PrimaryEmerald,
            contentColor = Color.White,
            disabledContainerColor = Color(0xFFCBD5E1),
            disabledContentColor = Color(0xFF64748B),
        ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
        modifier = modifier.touchTarget(),
    ) {
        if (glyph != null) {
            PosIcon(glyph, tint = if (enabled) Color.White else Color(0xFF64748B), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

internal fun Modifier.touchTarget(): Modifier = sizeIn(minWidth = 48.dp, minHeight = 48.dp).visibleKeyboardFocus()

/** Two-tone focus ring remains visible on both the white workspace and dark navigation rail. */
internal fun Modifier.visibleKeyboardFocus(): Modifier = this then VisibleKeyboardFocusElement

private data object VisibleKeyboardFocusElement : ModifierNodeElement<VisibleKeyboardFocusNode>() {
    override fun create(): VisibleKeyboardFocusNode = VisibleKeyboardFocusNode()
    override fun update(node: VisibleKeyboardFocusNode) = Unit
    override fun InspectorInfo.inspectableProperties() {
        name = "visibleKeyboardFocus"
    }
}

private class VisibleKeyboardFocusNode : Modifier.Node(), FocusEventModifierNode, DrawModifierNode {
    private var focused: Boolean = false

    override fun onFocusEvent(focusState: FocusState) {
        val next = focusState.isFocused
        if (focused != next) {
            focused = next
            invalidateDraw()
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (focused) {
            val inset = 1.5.dp.toPx()
            val radius = CornerRadius(11.dp.toPx())
            val bounds = Size((size.width - inset * 2).coerceAtLeast(0f), (size.height - inset * 2).coerceAtLeast(0f))
            drawRoundRect(PrimaryEmerald.copy(alpha = 0.85f), Offset(inset, inset), bounds, radius, style = Stroke(2.dp.toPx()))
        }
    }
}

@Composable
internal fun areaTitle(area: AppArea): String = copy(when (area) {
    AppArea.START -> Copy.CHOOSE_WORKSPACE
    AppArea.SIGN_IN -> Copy.SIGN_IN
    AppArea.SESSION -> Copy.SESSION_ACCESS
    AppArea.CASHIER -> Copy.CASHIER
    AppArea.ORDERS -> Copy.ORDERS
    AppArea.DRAWER -> Copy.DRAWER
    AppArea.STOCK -> Copy.STOCK
    AppArea.REPORTS -> Copy.REPORTS
    AppArea.SETUP -> Copy.SETUP
    AppArea.CATALOG -> Copy.CATALOG
    AppArea.PEOPLE -> Copy.PEOPLE
    AppArea.PURCHASING -> Copy.PURCHASING
    AppArea.DEVICES -> Copy.DEVICES
    AppArea.COMPANY_SETTINGS -> Copy.COMPANY_SETTINGS
})

internal fun areaGlyph(area: AppArea): Glyph = when (area) {
    AppArea.CASHIER -> Glyph.BAG
    AppArea.ORDERS -> Glyph.ORDER
    AppArea.DRAWER -> Glyph.WALLET
    AppArea.STOCK -> Glyph.BOX
    AppArea.CATALOG -> Glyph.GRID
    AppArea.REPORTS -> Glyph.CHART
    AppArea.PEOPLE, AppArea.SIGN_IN -> Glyph.PERSON
    AppArea.SESSION -> Glyph.LOCK
    AppArea.PURCHASING -> Glyph.TRUCK
    AppArea.DEVICES -> Glyph.PRINTER
    else -> Glyph.SETTINGS
}

internal enum class Glyph {
    BAG, ORDER, WALLET, BOX, CHART, SETTINGS, PERSON, SEARCH, PLUS, MINUS,
    BACK, EXIT, INFO, CHECK, MENU, LOCK, REFRESH,
    CHEVRON_DOWN, CHEVRON_RIGHT, WARNING, PRINTER, TRUCK, GRID, SHIELD,
}

/** Small code-native icon set; no font glyph tricks, bitmap downloads or image-cache identity. */
private val vectors: Map<Glyph, ImageVector> = Glyph.entries.associateWith { glyph ->
    ImageVector.Builder(
        glyph.name,
        24.dp,
        24.dp,
        24f,
        24f,
        autoMirror = glyph in setOf(Glyph.BACK, Glyph.EXIT, Glyph.CHEVRON_RIGHT),
    ).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            when (glyph) {
                Glyph.BAG -> { moveTo(4f, 7f); lineTo(20f, 7f); lineTo(19f, 21f); lineTo(5f, 21f); close(); moveTo(8f, 8f); lineTo(8f, 6f); curveTo(8f, 1f, 16f, 1f, 16f, 6f); lineTo(16f, 8f) }
                Glyph.ORDER -> { moveTo(6f, 3f); lineTo(18f, 3f); lineTo(18f, 21f); lineTo(6f, 21f); close(); moveTo(9f, 8f); lineTo(15f, 8f); moveTo(9f, 12f); lineTo(15f, 12f); moveTo(9f, 16f); lineTo(13f, 16f) }
                Glyph.WALLET -> { moveTo(20f, 7f); lineTo(4f, 7f); lineTo(4f, 20f); lineTo(20f, 20f); close(); moveTo(4f, 7f); lineTo(4f, 4f); lineTo(17f, 4f); lineTo(17f, 7f); moveTo(20f, 11f); lineTo(15f, 11f); lineTo(15f, 16f); lineTo(20f, 16f); moveTo(17f, 13.5f); lineTo(17.1f, 13.5f) }
                Glyph.BOX -> { moveTo(3f, 7f); lineTo(12f, 3f); lineTo(21f, 7f); lineTo(21f, 17f); lineTo(12f, 22f); lineTo(3f, 17f); close(); moveTo(3f, 7f); lineTo(12f, 12f); lineTo(21f, 7f); moveTo(12f, 12f); lineTo(12f, 22f); moveTo(8f, 5f); lineTo(17f, 10f) }
                Glyph.CHART -> { moveTo(4f, 3f); lineTo(4f, 20f); lineTo(21f, 20f); moveTo(8f, 16f); lineTo(8f, 12f); moveTo(13f, 16f); lineTo(13f, 6f); moveTo(18f, 16f); lineTo(18f, 9f) }
                Glyph.SETTINGS -> { moveTo(5f, 3f); lineTo(5f, 8f); moveTo(5f, 12f); lineTo(5f, 21f); moveTo(12f, 3f); lineTo(12f, 13f); moveTo(12f, 17f); lineTo(12f, 21f); moveTo(19f, 3f); lineTo(19f, 6f); moveTo(19f, 10f); lineTo(19f, 21f); moveTo(2f, 10f); lineTo(8f, 10f); moveTo(9f, 15f); lineTo(15f, 15f); moveTo(16f, 8f); lineTo(22f, 8f) }
                Glyph.PERSON -> { circle(12f, 7f, 4f); moveTo(4f, 21f); curveTo(4f, 11f, 20f, 11f, 20f, 21f) }
                Glyph.SEARCH -> { circle(10f, 10f, 6f); moveTo(14.5f, 14.5f); lineTo(21f, 21f) }
                Glyph.PLUS -> { moveTo(12f, 5f); lineTo(12f, 19f); moveTo(5f, 12f); lineTo(19f, 12f) }
                Glyph.MINUS -> { moveTo(5f, 12f); lineTo(19f, 12f) }
                Glyph.BACK -> { moveTo(14f, 5f); lineTo(7f, 12f); lineTo(14f, 19f); moveTo(7f, 12f); lineTo(21f, 12f) }
                Glyph.EXIT -> { moveTo(10f, 4f); lineTo(4f, 4f); lineTo(4f, 20f); lineTo(10f, 20f); moveTo(10f, 12f); lineTo(22f, 12f); moveTo(17f, 7f); lineTo(22f, 12f); lineTo(17f, 17f) }
                Glyph.INFO -> { circle(12f, 12f, 9f); moveTo(12f, 11f); lineTo(12f, 17f); moveTo(12f, 7f); lineTo(12f, 7.1f) }
                Glyph.CHECK -> { moveTo(4f, 12f); lineTo(9f, 17f); lineTo(20f, 6f) }
                Glyph.MENU -> { moveTo(4f, 6f); lineTo(20f, 6f); moveTo(4f, 12f); lineTo(20f, 12f); moveTo(4f, 18f); lineTo(20f, 18f) }
                Glyph.LOCK -> { moveTo(6f, 10f); lineTo(18f, 10f); lineTo(18f, 21f); lineTo(6f, 21f); close(); moveTo(8f, 10f); lineTo(8f, 6f); curveTo(8f, 1f, 16f, 1f, 16f, 6f); lineTo(16f, 10f); moveTo(12f, 14f); lineTo(12f, 17f) }
                Glyph.REFRESH -> { moveTo(20f, 9f); curveTo(18f, 2f, 7f, 1f, 4f, 9f); moveTo(20f, 4f); lineTo(20f, 9f); lineTo(15f, 9f); moveTo(4f, 15f); curveTo(6f, 22f, 17f, 23f, 20f, 15f); moveTo(4f, 20f); lineTo(4f, 15f); lineTo(9f, 15f) }
                Glyph.CHEVRON_DOWN -> { moveTo(6f, 9f); lineTo(12f, 15f); lineTo(18f, 9f) }
                Glyph.CHEVRON_RIGHT -> { moveTo(9f, 6f); lineTo(15f, 12f); lineTo(9f, 18f) }
                Glyph.WARNING -> { moveTo(12f, 3f); lineTo(22f, 20f); lineTo(2f, 20f); close(); moveTo(12f, 9f); lineTo(12f, 14f); moveTo(12f, 17f); lineTo(12f, 17.2f) }
                Glyph.PRINTER -> { moveTo(6f, 9f); lineTo(6f, 3f); lineTo(18f, 3f); lineTo(18f, 9f); moveTo(6f, 18f); lineTo(3f, 18f); lineTo(3f, 10f); lineTo(21f, 10f); lineTo(21f, 18f); lineTo(18f, 18f); moveTo(6f, 14f); lineTo(18f, 14f); lineTo(18f, 21f); lineTo(6f, 21f); close() }
                Glyph.TRUCK -> { moveTo(2f, 6f); lineTo(15f, 6f); lineTo(15f, 16f); lineTo(2f, 16f); close(); moveTo(15f, 9f); lineTo(20f, 9f); lineTo(22f, 12f); lineTo(22f, 16f); lineTo(15f, 16f); circle(6.5f, 18f, 2f); circle(18.5f, 18f, 2f) }
                Glyph.GRID -> { moveTo(4f, 4f); lineTo(10f, 4f); lineTo(10f, 10f); lineTo(4f, 10f); close(); moveTo(14f, 4f); lineTo(20f, 4f); lineTo(20f, 10f); lineTo(14f, 10f); close(); moveTo(4f, 14f); lineTo(10f, 14f); lineTo(10f, 20f); lineTo(4f, 20f); close(); moveTo(14f, 14f); lineTo(20f, 14f); lineTo(20f, 20f); lineTo(14f, 20f); close() }
                Glyph.SHIELD -> { moveTo(12f, 3f); lineTo(20f, 6f); lineTo(20f, 12f); curveTo(20f, 17f, 16f, 20f, 12f, 21f); curveTo(8f, 20f, 4f, 17f, 4f, 12f); lineTo(4f, 6f); close() }
            }
        }
    }.build()
}

private fun PathBuilder.circle(x: Float, y: Float, radius: Float) {
    moveTo(x + radius, y)
    arcTo(radius, radius, 0f, true, true, x - radius, y)
    arcTo(radius, radius, 0f, true, true, x + radius, y)
    close()
}

@Composable
internal fun PosIcon(glyph: Glyph, description: String? = null, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Icon(vectors.getValue(glyph), description, modifier.size(22.dp), tint = tint)
}
