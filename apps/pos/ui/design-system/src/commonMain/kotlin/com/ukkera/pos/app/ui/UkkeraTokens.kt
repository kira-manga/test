package com.ukkera.pos.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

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

public val UkkeraDarkTokens: UkkeraTokens = UkkeraTokens(
    brand = UkBrandTokens(
        primary = Color(0xFF14B8A6),         // Bright Ukkera Teal on dark surfaces
        primaryDark = Color(0xFF2DD4BF),     // High-contrast teal accent for dark headings/totals
        primaryDeep = Color(0xFF38BDF8),     // Secondary sky accent on dark
        secondary = Color(0xFF818CF8),       // Indigo accent on dark
        action = Color(0xFF0D9488),          // Governed dark-mode primary button fill (WCAG AA vs #041A18 / #FFFFFF)
        actionOn = Color(0xFFFFFFFF),        // Crisp white label on action CTA
        container = Color(0xFF134E4A),       // Deep teal container surface on dark
        containerBorder = Color(0xFF2DD4BF), // High-visibility container border
        onContainer = Color(0xFFCCFBF1),     // >= 9.5:1 on container
        ink = Color(0xFFF8FAFC),             // Light ink on dark
    ),
    surface = UkSurfaceTokens(
        page = Color(0xFF0B1220),            // Deep slate workspace canvas
        card = Color(0xFF111827),            // Elevated dark card surface
        raised = Color(0xFF1E293B),          // Raised modal/sheet surface
        sunken = Color(0xFF1A2234),          // Sunken track / subtle panel
        hover = Color(0xFF263248),           // Hover state on dark
        input = Color(0xFF0F172A),           // Crisp dark input field fill
        scrim = Color(0x99020617),           // Deep modal scrim
        disabled = Color(0xFF1E293B),
    ),
    text = UkTextTokens(
        primary = Color(0xFFF8FAFC),         // >= 16:1 on dark card
        secondary = Color(0xFFCBD5E1),       // >= 11:1 on dark card
        muted = Color(0xFF94A3B8),           // >= 6.4:1 on dark card / >= 7.1:1 on dark page
        disabled = Color(0xFF64748B),
        onBrand = Color(0xFFFFFFFF),
        link = Color(0xFF2DD4BF),            // >= 9.6:1 on dark card
        inverse = Color(0xFF0F172A),
    ),
    border = UkBorderTokens(
        subtle = Color(0xFF1E293B),
        default = Color(0xFF334155),
        strong = Color(0xFF475569),
        focus = Color(0xFF2DD4BF),           // WCAG 2.2 AA focus ring on dark surfaces
        input = Color(0xFF64748B),           // >= 3.3:1 UI component boundary on dark card
    ),
    status = UkStatusTokens(
        success = UkStatusTone(
            main = Color(0xFF10B981),
            action = Color(0xFF059669),
            on = Color(0xFFFFFFFF),
            surface = Color(0xFF064E3B),
            text = Color(0xFFA7F3D0),        // >= 8.2:1 on dark success surface
            border = Color(0xFF10B981),
        ),
        warning = UkStatusTone(
            main = Color(0xFFF59E0B),
            action = Color(0xFFD97706),
            on = Color(0xFF0F172A),
            surface = Color(0xFF451A03),
            text = Color(0xFFFDE68A),        // >= 11.2:1 on dark warning surface
            border = Color(0xFFB45309),
        ),
        danger = UkStatusTone(
            main = Color(0xFFEF4444),
            action = Color(0xFFDC2626),
            on = Color(0xFFFFFFFF),
            surface = Color(0xFF450A0A),
            text = Color(0xFFFECACA),        // >= 10.6:1 on dark danger surface
            border = Color(0xFFB91C1C),
        ),
        info = UkStatusTone(
            main = Color(0xFF38BDF8),
            action = Color(0xFF0284C7),
            on = Color(0xFFFFFFFF),
            surface = Color(0xFF0C4A6E),
            text = Color(0xFFBAE6FD),        // >= 8.3:1 on dark info surface
            border = Color(0xFF0284C7),
        ),
        neutral = UkStatusTone(
            main = Color(0xFF94A3B8),
            action = Color(0xFF475569),
            on = Color(0xFFFFFFFF),
            surface = Color(0xFF1E293B),
            text = Color(0xFFCBD5E1),        // >= 9.6:1 on dark neutral surface
            border = Color(0xFF475569),
        ),
    ),
)

public val LocalUkkeraTokens = staticCompositionLocalOf { UkkeraLightTokens }

// Semantic POS token aliases bound dynamically to active Ukkera UXM tokens (light & dark) — zero raw hex sprawl.
public val BrandTeal: Color @Composable get() = LocalUkkeraTokens.current.brand.primary
public val CanvasBg: Color @Composable get() = LocalUkkeraTokens.current.surface.page
public val Paper: Color @Composable get() = LocalUkkeraTokens.current.surface.page
public val SurfaceWhite: Color @Composable get() = LocalUkkeraTokens.current.surface.card
public val SurfaceSubtle: Color @Composable get() = LocalUkkeraTokens.current.surface.sunken
public val Forest: Color @Composable get() = LocalUkkeraTokens.current.brand.primaryDark
public val PrimaryEmerald: Color @Composable get() = LocalUkkeraTokens.current.brand.action
public val PrimaryPressed: Color @Composable get() = LocalUkkeraTokens.current.brand.onContainer
public val Mint: Color @Composable get() = LocalUkkeraTokens.current.brand.container
public val OnMint: Color @Composable get() = LocalUkkeraTokens.current.brand.onContainer
public val BrandContainerBorder: Color @Composable get() = LocalUkkeraTokens.current.brand.containerBorder
public val TextPrimary: Color @Composable get() = LocalUkkeraTokens.current.text.primary
public val Muted: Color @Composable get() = LocalUkkeraTokens.current.text.secondary
public val TextMuted: Color @Composable get() = LocalUkkeraTokens.current.text.muted
public val Outline: Color @Composable get() = LocalUkkeraTokens.current.border.default
public val OutlineSubtle: Color @Composable get() = LocalUkkeraTokens.current.border.subtle
public val InputOutline: Color @Composable get() = LocalUkkeraTokens.current.border.input
public val DisabledSurface: Color @Composable get() = LocalUkkeraTokens.current.surface.disabled
public val DisabledText: Color @Composable get() = LocalUkkeraTokens.current.text.disabled
public val SuccessSurface: Color @Composable get() = LocalUkkeraTokens.current.status.success.surface
public val SuccessBorder: Color @Composable get() = LocalUkkeraTokens.current.status.success.border
public val SuccessText: Color @Composable get() = LocalUkkeraTokens.current.status.success.text
public val AmberSurface: Color @Composable get() = LocalUkkeraTokens.current.status.warning.surface
public val AmberText: Color @Composable get() = LocalUkkeraTokens.current.status.warning.text
public val AmberBorder: Color @Composable get() = LocalUkkeraTokens.current.status.warning.border
public val ErrorSurface: Color @Composable get() = LocalUkkeraTokens.current.status.danger.surface
public val ErrorText: Color @Composable get() = LocalUkkeraTokens.current.status.danger.text
public val ErrorBorder: Color @Composable get() = LocalUkkeraTokens.current.status.danger.border
public val DangerAction: Color @Composable get() = LocalUkkeraTokens.current.status.danger.action
public val InfoSurface: Color @Composable get() = LocalUkkeraTokens.current.status.info.surface
public val InfoText: Color @Composable get() = LocalUkkeraTokens.current.status.info.text
public val InfoBorder: Color @Composable get() = LocalUkkeraTokens.current.status.info.border

