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
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.Money

/**
 * Official Ukkera Modern UX (`UXM-2.1`) semantic token architecture for POS KMP/Compose.
 *
 * Values map directly to `MainUtil/DesignSystem/tokens/` (`semantic.light.ts`, `scales.ts`,
 * and UXM-2.1 governed contrast roles):
 * - Brand primary (`#00A699` Ukkera Teal) owns active rail bars and brand badges; high-contrast
 *   brand-teal `#00665E` + white halo (`border.focus`) owns two-tone keyboard focus rings.
 * - Governed `brand.action` (`#215968` Deep Teal) + `brand.actionOn` (`#FFFFFF`) guarantee
 *   WCAG 2.2 AA/AAA contrast (7.73:1 text, 7.73:1 fill-vs-card boundary).
 * - Governed `danger.action` (`#BB3E3E`) + `danger.on` (`#FFFFFF`) guarantee >= 5.4:1 contrast.
 * - Surface chrome stays native (`#FFFFFF` cards & rails on `#F8FAFC` workspace canvas).
 */
public data class UkBrandTokens(
    val primary: Color,
    val primaryDark: Color,
    val primaryDeep: Color,
    val secondary: Color,
    val action: Color,
    val actionOn: Color,
    val container: Color,
    val containerBorder: Color,
    val onContainer: Color,
    val ink: Color,
)

public data class UkSurfaceTokens(
    val page: Color,
    val card: Color,
    val raised: Color,
    val sunken: Color,
    val hover: Color,
    val input: Color,
    val scrim: Color,
    val disabled: Color,
)

public data class UkTextTokens(
    val primary: Color,
    val secondary: Color,
    val muted: Color,
    val disabled: Color,
    val onBrand: Color,
    val link: Color,
    val inverse: Color,
)

public data class UkBorderTokens(
    val subtle: Color,
    val default: Color,
    val strong: Color,
    val focus: Color,
    val input: Color,
)

public data class UkStatusTone(
    val main: Color,
    val action: Color,
    val on: Color,
    val surface: Color,
    val text: Color,
    val border: Color,
)

public data class UkStatusTokens(
    val success: UkStatusTone,
    val warning: UkStatusTone,
    val danger: UkStatusTone,
    val info: UkStatusTone,
    val neutral: UkStatusTone,
)

public data class UkSpacingTokens(
    val space1: Dp = 4.dp,
    val space2: Dp = 8.dp,
    val space3: Dp = 12.dp,
    val space4: Dp = 16.dp,
    val space5: Dp = 20.dp,
    val space6: Dp = 24.dp,
    val space8: Dp = 32.dp,
    val page: Dp = 20.dp,
)

public data class UkRadiusTokens(
    val sm: Dp = 4.dp,
    val md: Dp = 6.dp,
    val lg: Dp = 8.dp,
    val xl: Dp = 12.dp,
    val xxl: Dp = 16.dp,
    val pill: Dp = 999.dp,
)

public data class UkMotionTokens(
    val fastMs: Int = 120,
    val baseMs: Int = 200,
    val slowMs: Int = 320,
)

public data class UkkeraTokens(
    val brand: UkBrandTokens,
    val surface: UkSurfaceTokens,
    val text: UkTextTokens,
    val border: UkBorderTokens,
    val status: UkStatusTokens,
    val spacing: UkSpacingTokens = UkSpacingTokens(),
    val radius: UkRadiusTokens = UkRadiusTokens(),
    val motion: UkMotionTokens = UkMotionTokens(),
)

public val UkkeraLightTokens: UkkeraTokens = UkkeraTokens(
    brand = UkBrandTokens(
        primary = Color(0xFF00A699),         // --u-brand-primary (Ukkera Teal)
        primaryDark = Color(0xFF215968),     // --u-brand-primary-dark (Ukkera Deep Teal)
        primaryDeep = Color(0xFF0891B2),     // --u-brand-primary-deep
        secondary = Color(0xFF4F46E5),       // --u-brand-secondary
        action = Color(0xFF215968),          // --u-brand-action (governed WCAG AA 7.73:1 vs #FFF)
        actionOn = Color(0xFFFFFFFF),        // --u-brand-action-on
        container = Color(0xFFE0F4F3),       // composite of rgba(0,166,153,0.12) over #FFFFFF
        containerBorder = Color(0xFF99DAD4), // composite of rgba(0,166,153,0.38) over #FFFFFF
        onContainer = Color(0xFF15434F),     // >= 9.9:1 on container
        ink = Color(0xFF0F172A),             // --u-brand-ink
    ),
    surface = UkSurfaceTokens(
        page = Color(0xFFF8FAFC),            // --u-surface-sunken (crisp workspace backdrop)
        card = Color(0xFFFFFFFF),            // --u-surface-card
        raised = Color(0xFFFFFFFF),          // --u-surface-raised
        sunken = Color(0xFFF4F6F8),          // subtle sunken control / chip track
        hover = Color(0xFFF4F4F5),           // --u-surface-hover
        input = Color(0xFFFDFDFD),           // --u-surface-input
        scrim = Color(0x4D090C12),           // --u-scrim (rgba(9,12,18,0.30))
        disabled = Color(0xFFE2E8F0),
    ),
    text = UkTextTokens(
        primary = Color(0xFF1A1A1A),         // --u-text-primary (17.4:1 on #FFFFFF)
        secondary = Color(0xFF555555),       // --u-text-secondary (7.46:1 on #FFFFFF)
        muted = Color(0xFF64748B),           // WCAG AA 4.76:1 on #FFFFFF / 4.55:1 on #F8FAFC
        disabled = Color(0xFF64748B),
        onBrand = Color(0xFFFFFFFF),         // --u-text-on-brand
        link = Color(0xFF215968),            // governed AA link ink
        inverse = Color(0xFFFFFFFF),         // --u-text-inverse
    ),
    border = UkBorderTokens(
        subtle = Color(0xFFEEEEEE),          // --u-border-subtle
        default = Color(0xFFDDDDDD),         // --u-border-default
        strong = Color(0xFFD2D2D2),          // --u-border-strong
        focus = Color(0xFF00665E),           // --u-border-focus (WCAG 2.2 AA 6.86:1 vs #FFF, 5.27:1 vs #D0E6E6)
        input = Color(0xFF7C8B9A),           // >= 3.4:1 UI component boundary on #FFFFFF
    ),
    status = UkStatusTokens(
        success = UkStatusTone(
            main = Color(0xFF215968),
            action = Color(0xFF215968),
            on = Color(0xFFFFFFFF),
            surface = Color(0xFFE6F7F5),
            text = Color(0xFF046C4E),        // >= 5.8:1 on surface
            border = Color(0xFF99DFD4),
        ),
        warning = UkStatusTone(
            main = Color(0xFFFFB800),
            action = Color(0xFFB45309),
            on = Color(0xFF1A1A1A),
            surface = Color(0xFFFEF6D8),
            text = Color(0xFF92400E),        // >= 6.7:1 on surface
            border = Color(0xFFF5D576),
        ),
        danger = UkStatusTone(
            main = Color(0xFFD94848),
            action = Color(0xFFBB3E3E),      // --u-danger-action (5.4:1 vs #FFFFFF)
            on = Color(0xFFFFFFFF),
            surface = Color(0xFFFEECEC),
            text = Color(0xFFB91C1C),        // >= 5.7:1 on surface
            border = Color(0xFFF8C4C4),
        ),
        info = UkStatusTone(
            main = Color(0xFF1B7BBB),
            action = Color(0xFF1B7BBB),
            on = Color(0xFFFFFFFF),
            surface = Color(0xFFE8F4FB),
            text = Color(0xFF145D8E),        // >= 6.3:1 on surface
            border = Color(0xFFB6DCF2),
        ),
        neutral = UkStatusTone(
            main = Color(0xFF64748B),
            action = Color(0xFF475569),
            on = Color(0xFFFFFFFF),
            surface = Color(0xFFF1F5F9),
            text = Color(0xFF475569),        // >= 6.8:1 on surface
            border = Color(0xFFCBD5E1),
        ),
    ),
)

public val LocalUkkeraTokens = staticCompositionLocalOf { UkkeraLightTokens }

// Semantic POS token aliases bound directly to official Ukkera UXM tokens — zero raw hex sprawl.
public val BrandTeal: Color = UkkeraLightTokens.brand.primary
public val CanvasBg: Color = UkkeraLightTokens.surface.page
internal val Paper: Color = UkkeraLightTokens.surface.page
public val SurfaceWhite: Color = UkkeraLightTokens.surface.card
internal val SurfaceSubtle: Color = UkkeraLightTokens.surface.sunken
public val Forest: Color = UkkeraLightTokens.brand.primaryDark
public val PrimaryEmerald: Color = UkkeraLightTokens.brand.action
internal val PrimaryPressed: Color = UkkeraLightTokens.brand.onContainer
internal val Mint: Color = UkkeraLightTokens.brand.container
internal val OnMint: Color = UkkeraLightTokens.brand.onContainer
internal val BrandContainerBorder: Color = UkkeraLightTokens.brand.containerBorder
internal val TextPrimary: Color = UkkeraLightTokens.text.primary
internal val Muted: Color = UkkeraLightTokens.text.secondary
internal val TextMuted: Color = UkkeraLightTokens.text.muted
internal val Outline: Color = UkkeraLightTokens.border.default
internal val OutlineSubtle: Color = UkkeraLightTokens.border.subtle
internal val InputOutline: Color = UkkeraLightTokens.border.input
internal val DisabledSurface: Color = UkkeraLightTokens.surface.disabled
internal val DisabledText: Color = UkkeraLightTokens.text.disabled
internal val SuccessSurface: Color = UkkeraLightTokens.status.success.surface
internal val SuccessBorder: Color = UkkeraLightTokens.status.success.border
internal val SuccessText: Color = UkkeraLightTokens.status.success.text
internal val AmberSurface: Color = UkkeraLightTokens.status.warning.surface
internal val AmberText: Color = UkkeraLightTokens.status.warning.text
internal val AmberBorder: Color = UkkeraLightTokens.status.warning.border
internal val ErrorSurface: Color = UkkeraLightTokens.status.danger.surface
internal val ErrorText: Color = UkkeraLightTokens.status.danger.text
internal val ErrorBorder: Color = UkkeraLightTokens.status.danger.border
internal val DangerAction: Color = UkkeraLightTokens.status.danger.action
internal val InfoSurface: Color = UkkeraLightTokens.status.info.surface
internal val InfoText: Color = UkkeraLightTokens.status.info.text
internal val InfoBorder: Color = UkkeraLightTokens.status.info.border

// Every Material 3 role is explicitly bound to Ukkera UXM tokens — zero inherited purple/lavender.
private val PosColorScheme = lightColorScheme(
    primary = UkkeraLightTokens.brand.action,
    onPrimary = UkkeraLightTokens.brand.actionOn,
    primaryContainer = UkkeraLightTokens.brand.container,
    onPrimaryContainer = UkkeraLightTokens.brand.onContainer,
    secondary = UkkeraLightTokens.status.neutral.action,
    onSecondary = UkkeraLightTokens.text.onBrand,
    secondaryContainer = UkkeraLightTokens.brand.container,
    onSecondaryContainer = UkkeraLightTokens.brand.onContainer,
    tertiary = UkkeraLightTokens.brand.primaryDeep,
    onTertiary = UkkeraLightTokens.text.onBrand,
    tertiaryContainer = UkkeraLightTokens.status.info.surface,
    onTertiaryContainer = UkkeraLightTokens.status.info.text,
    background = UkkeraLightTokens.surface.page,
    onBackground = UkkeraLightTokens.text.primary,
    surface = UkkeraLightTokens.surface.card,
    onSurface = UkkeraLightTokens.text.primary,
    surfaceVariant = UkkeraLightTokens.surface.sunken,
    onSurfaceVariant = UkkeraLightTokens.text.secondary,
    surfaceTint = Color.Transparent,
    inverseSurface = UkkeraLightTokens.brand.ink,
    inverseOnSurface = UkkeraLightTokens.text.inverse,
    inversePrimary = UkkeraLightTokens.brand.primary,
    outline = UkkeraLightTokens.border.input,
    outlineVariant = UkkeraLightTokens.border.default,
    error = UkkeraLightTokens.status.danger.action,
    onError = UkkeraLightTokens.status.danger.on,
    errorContainer = UkkeraLightTokens.status.danger.surface,
    onErrorContainer = UkkeraLightTokens.status.danger.text,
    scrim = UkkeraLightTokens.surface.scrim,
    surfaceBright = UkkeraLightTokens.surface.card,
    surfaceDim = UkkeraLightTokens.border.default,
    surfaceContainerLowest = UkkeraLightTokens.surface.card,
    surfaceContainerLow = UkkeraLightTokens.surface.page,
    surfaceContainer = UkkeraLightTokens.surface.sunken,
    surfaceContainerHigh = UkkeraLightTokens.surface.hover,
    surfaceContainerHighest = UkkeraLightTokens.brand.container,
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
    extraSmall = RoundedCornerShape(UkkeraLightTokens.radius.sm),
    small = RoundedCornerShape(UkkeraLightTokens.radius.lg),
    medium = RoundedCornerShape(UkkeraLightTokens.radius.xl),
    large = RoundedCornerShape(UkkeraLightTokens.radius.xxl),
    extraLarge = RoundedCornerShape(20.dp),
)

@Composable
public fun PosTheme(content: @Composable () -> Unit) {
    val typography = if (LocalAppLanguage.current == AppLanguage.ARABIC) PosArabicTypography else PosEnglishTypography
    CompositionLocalProvider(LocalUkkeraTokens provides UkkeraLightTokens) {
        MaterialTheme(
            colorScheme = PosColorScheme,
            typography = typography,
            shapes = PosShapes,
            content = content,
        )
    }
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
        else -> Quad(SuccessSurface, SuccessBorder, SuccessText, Glyph.INFO)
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
        color = if (accent) SuccessSurface else SurfaceWhite,
        shape = RoundedCornerShape(UkkeraLightTokens.radius.xl),
        border = BorderStroke(1.dp, if (accent) SuccessBorder else Outline),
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
        shape = RoundedCornerShape(UkkeraLightTokens.radius.lg),
        colors = ButtonDefaults.buttonColors(
            containerColor = PrimaryEmerald,
            contentColor = UkkeraLightTokens.brand.actionOn,
            disabledContainerColor = DisabledSurface,
            disabledContentColor = DisabledText,
        ),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
        modifier = modifier.touchTarget(),
    ) {
        if (glyph != null) {
            PosIcon(
                glyph,
                tint = if (enabled) UkkeraLightTokens.brand.actionOn else DisabledText,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Refined tonal secondary button — clear visual step below PosPrimaryButton without boxy outline noise. */
@Composable
internal fun PosSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    glyph: Glyph? = null,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(UkkeraLightTokens.radius.lg),
        colors = ButtonDefaults.buttonColors(
            containerColor = SurfaceWhite,
            contentColor = TextPrimary,
            disabledContainerColor = SurfaceSubtle,
            disabledContentColor = DisabledText,
        ),
        border = BorderStroke(1.dp, Outline),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp),
        modifier = modifier.touchTarget(),
    ) {
        if (glyph != null) {
            PosIcon(glyph, tint = if (enabled) PrimaryEmerald else DisabledText, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Modern commercial Top App Bar shared across Entry, Setup, Pairing, and Workspace screens.
 * Crisp white surface, subtle hairline bottom divider, balanced 58dp rhythm, and sleek pill/tonal actions.
 */
@Composable
internal fun PosTopAppBar(
    title: String,
    subtitle: String? = null,
    statusPill: (@Composable () -> Unit)? = null,
    showBrandMark: Boolean = false,
    compact: Boolean = false,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Surface(color = SurfaceWhite, shadowElevation = 0.dp) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 58.dp)
                    .padding(horizontal = if (compact) 12.dp else 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
            ) {
                if (navigationIcon != null) {
                    navigationIcon()
                }
                if (showBrandMark) {
                    Surface(
                        color = BrandTeal,
                        shape = RoundedCornerShape(UkkeraLightTokens.radius.lg),
                    ) {
                        PosIcon(
                            Glyph.BAG,
                            tint = UkkeraLightTokens.brand.actionOn,
                            modifier = Modifier.padding(7.dp).size(17.dp),
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = title,
                            style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (statusPill != null) {
                            statusPill()
                        }
                    }
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    content = actions,
                )
            }
            HorizontalDivider(thickness = 1.dp, color = OutlineSubtle)
        }
    }
}

/** Sleek tonal 36dp icon button inside a 48dp accessible hit area for Top App Bars and compact toolbars. */
@Composable
internal fun PosTopBarIconButton(
    glyph: Glyph,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = TextPrimary,
    emphasized: Boolean = false,
) {
    val bg = when {
        !enabled -> SurfaceSubtle.copy(alpha = 0.5f)
        emphasized -> Mint
        else -> SurfaceSubtle
    }
    val border = when {
        !enabled -> Outline.copy(alpha = 0.6f)
        emphasized -> BrandContainerBorder
        else -> OutlineSubtle
    }
    Box(
        modifier = modifier
            .touchTarget()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = bg,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, border),
        ) {
            PosIcon(
                glyph = glyph,
                tint = if (enabled) tint else Muted.copy(alpha = 0.5f),
                modifier = Modifier.padding(8.dp).size(18.dp),
            )
        }
    }
}

/** Compact pill-shaped button for Top App Bar text actions (Language switch, Lock setup, Back label). */
@Composable
internal fun PosTopBarPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    glyph: Glyph? = null,
    contentDescriptionText: String? = null,
) {
    Box(
        modifier = modifier
            .touchTarget()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .let { base ->
                if (contentDescriptionText != null) base.semantics { contentDescription = contentDescriptionText } else base
            },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = SurfaceSubtle,
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(1.dp, Outline),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (glyph != null) {
                    PosIcon(
                        glyph = glyph,
                        tint = if (enabled) TextPrimary else Muted,
                        modifier = Modifier.size(15.dp),
                    )
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled) TextPrimary else Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Subtle vertical hairline separator between Top App Bar action groups. */
@Composable
internal fun PosTopBarDivider() {
    VerticalDivider(
        modifier = Modifier.height(22.dp).padding(horizontal = 2.dp),
        thickness = 1.dp,
        color = Outline,
    )
}

/**
 * Structured commercial interactive row (Square / Shopify / Linear settings & hub list item).
 * Eliminates piles of stacked full-width outlined buttons.
 */
@Composable
internal fun PosActionRow(
    title: String,
    subtitle: String? = null,
    glyph: Glyph,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Boolean = false,
    badge: String? = null,
) {
    val iconBg = when {
        !enabled -> SurfaceSubtle
        accent -> Mint
        else -> SurfaceSubtle
    }
    val iconTint = when {
        !enabled -> Muted.copy(alpha = 0.5f)
        accent -> PrimaryEmerald
        else -> Forest
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .touchTarget()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(color = iconBg, shape = RoundedCornerShape(10.dp)) {
            PosIcon(glyph = glyph, tint = iconTint, modifier = Modifier.padding(9.dp).size(19.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (enabled) TextPrimary else Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (!badge.isNullOrBlank()) {
                    StatusPill(text = badge, info = true)
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        PosIcon(
            glyph = Glyph.CHEVRON_RIGHT,
            tint = if (enabled) Muted else Muted.copy(alpha = 0.4f),
            modifier = Modifier.size(18.dp),
        )
    }
}

/** Crisp elevated white container grouping multiple PosActionRows with clean hairline dividers. */
@Composable
internal fun PosActionCardGroup(
    modifier: Modifier = Modifier,
    headerTitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!headerTitle.isNullOrBlank()) {
            Text(
                text = headerTitle,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = Muted,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = SurfaceWhite,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, Outline),
            shadowElevation = 1.dp,
        ) {
            Column(Modifier.fillMaxWidth(), content = content)
        }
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
            // Two-tone WCAG 2.2 AA focus ring: inner white separation halo (>= 5.42:1 vs dark CTAs)
            // plus outer deep Ukkera brand-teal stroke (>= 5.27:1 vs white, page, and #D0E6E6 nav fill).
            val innerInset = 3.dp.toPx()
            val innerBounds = Size(
                (size.width - innerInset * 2).coerceAtLeast(0f),
                (size.height - innerInset * 2).coerceAtLeast(0f),
            )
            drawRoundRect(
                UkkeraLightTokens.surface.card,
                Offset(innerInset, innerInset),
                innerBounds,
                CornerRadius(9.dp.toPx()),
                style = Stroke(1.5.dp.toPx()),
            )
            val outerInset = 1.dp.toPx()
            val outerBounds = Size(
                (size.width - outerInset * 2).coerceAtLeast(0f),
                (size.height - outerInset * 2).coerceAtLeast(0f),
            )
            drawRoundRect(
                UkkeraLightTokens.border.focus,
                Offset(outerInset, outerInset),
                outerBounds,
                CornerRadius(11.dp.toPx()),
                style = Stroke(2.dp.toPx()),
            )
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
