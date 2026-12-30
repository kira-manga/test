package com.ukkera.pos.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Ukkera Modern POS Design System token architecture (Square / Toast / Lightspeed-class).
 *
 * - Warm architectural alabaster canvas (`#F6F4F0`) with crisp pure-white cards (`#FFFFFF`) and
 *   warm hairline borders (`#E6E2DA`).
 * - Dark Obsidian navigation chrome (`#14171C` / `#1E232B` / `#2A313D`) for desktop & tablet rails.
 * - Signature Royal Cobalt (`#2563EB` / `#1D4ED8`) for primary actions, active selections, and
 *   focus rings (WCAG 2.2 AA >= 5.1:1 with white text).
 * - Semantic Checkout & Ready Emerald (`#059669` / `#047857`) reserved for Charge/Pay CTAs, live
 *   ready status badges, and positive confirmations.
 */
@Immutable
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

@Immutable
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

@Immutable
public data class UkSidebarTokens(
    val background: Color = Color(0xFF14171C),
    val surface: Color = Color(0xFF1E232B),
    val border: Color = Color(0xFF2A313D),
    val activeBg: Color = Color(0xFF2563EB),
    val activeText: Color = Color(0xFFFFFFFF),
    val text: Color = Color(0xFFF8FAFC),
    val muted: Color = Color(0xFF94A3B8),
)

@Immutable
public data class UkTextTokens(
    val primary: Color,
    val secondary: Color,
    val muted: Color,
    val disabled: Color,
    val onBrand: Color,
    val link: Color,
    val inverse: Color,
)

@Immutable
public data class UkBorderTokens(
    val subtle: Color,
    val default: Color,
    val strong: Color,
    val focus: Color,
    val input: Color,
)

@Immutable
public data class UkStatusTone(
    val main: Color,
    val action: Color,
    val on: Color,
    val surface: Color,
    val text: Color,
    val border: Color,
)

@Immutable
public data class UkStatusTokens(
    val success: UkStatusTone,
    val warning: UkStatusTone,
    val danger: UkStatusTone,
    val info: UkStatusTone,
    val neutral: UkStatusTone,
)

@Immutable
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

@Immutable
public data class UkRadiusTokens(
    val sm: Dp = 6.dp,
    val md: Dp = 8.dp,
    val lg: Dp = 10.dp,
    val xl: Dp = 12.dp,
    val xxl: Dp = 16.dp,
    val pill: Dp = 999.dp,
)

@Immutable
public data class UkMotionTokens(
    val fastMs: Int = 120,
    val baseMs: Int = 200,
    val slowMs: Int = 320,
)

@Immutable
public data class UkkeraTokens(
    val brand: UkBrandTokens,
    val surface: UkSurfaceTokens,
    val text: UkTextTokens,
    val border: UkBorderTokens,
    val status: UkStatusTokens,
    val sidebar: UkSidebarTokens = UkSidebarTokens(),
    val spacing: UkSpacingTokens = UkSpacingTokens(),
    val radius: UkRadiusTokens = UkRadiusTokens(),
    val motion: UkMotionTokens = UkMotionTokens(),
)

public val UkkeraLightTokens: UkkeraTokens = UkkeraTokens(
    brand = UkBrandTokens(
        primary = Color(0xFF2563EB),         // Signature Royal Cobalt
        primaryDark = Color(0xFF1D4ED8),     // Pressed / Deep Royal Cobalt
        primaryDeep = Color(0xFF1E40AF),     // Cobalt 800
        secondary = Color(0xFF059669),       // Semantic Checkout Emerald
        action = Color(0xFF2563EB),          // Royal Cobalt CTA (>= 5.1:1 vs #FFFFFF, >= 4.7:1 vs #F6F4F0)
        actionOn = Color(0xFFFFFFFF),        // Crisp white label on Cobalt CTA
        container = Color(0xFFEFF6FF),       // Soft Cobalt tint surface
        containerBorder = Color(0xFFBFDBFE), // Cobalt hairline tint border
        onContainer = Color(0xFF1E3A8A),     // Deep Cobalt ink (>= 9.1:1 on container)
        ink = Color(0xFF14171C),             // Dark Obsidian ink
    ),
    surface = UkSurfaceTokens(
        page = Color(0xFFF6F4F0),            // Warm architectural alabaster/stone canvas
        card = Color(0xFFFFFFFF),            // Crisp elevated white surface
        raised = Color(0xFFFFFFFF),          // Raised modal/sheet surface
        sunken = Color(0xFFEFECE6),          // Warm recessed well / secondary chip fill
        hover = Color(0xFFEAE6DF),           // Subtle warm hover state
        input = Color(0xFFFFFFFF),           // Clean white text field fill
        scrim = Color(0x5214171C),           // Obsidian scrim
        disabled = Color(0xFFE6E2DA),
    ),
    text = UkTextTokens(
        primary = Color(0xFF111827),         // Crisp Charcoal ink (>= 16:1 on page/card)
        secondary = Color(0xFF4B5563),       // Calm Neutral Slate (>= 6.6:1 on page/card)
        muted = Color(0xFF5B6472),           // Muted secondary metadata (>= 5.4:1 on page/card)
        disabled = Color(0xFF6B7280),
        onBrand = Color(0xFFFFFFFF),
        link = Color(0xFF1D4ED8),            // Deep Royal Cobalt link (>= 6.7:1 on white)
        inverse = Color(0xFFFFFFFF),
    ),
    border = UkBorderTokens(
        subtle = Color(0xFFECE8E1),          // Ultra-fine warm divider
        default = Color(0xFFE6E2DA),         // Warm architectural hairline border
        strong = Color(0xFFD4CEC4),          // Emphasized stone border
        focus = Color(0xFF1D4ED8),           // High-contrast Cobalt focus ring (>= 5.2:1 vs all surfaces)
        input = Color(0xFF78716C),           // Warm stone input outline (>= 4.8:1 vs white)
    ),
    status = UkStatusTokens(
        success = UkStatusTone(
            main = Color(0xFF059669),        // Crisp Checkout Emerald
            action = Color(0xFF047857),      // Rich Emerald 700 (>= 5.4:1 vs white)
            on = Color(0xFFFFFFFF),
            surface = Color(0xFFECFDF5),     // Soft Emerald tint
            text = Color(0xFF065F46),        // Deep Emerald ink (>= 7.3:1 on surface)
            border = Color(0xFFA7F3D0),      // Crisp Emerald border
        ),
        warning = UkStatusTone(
            main = Color(0xFFD97706),
            action = Color(0xFFB45309),
            on = Color(0xFF111827),
            surface = Color(0xFFFFFBEB),
            text = Color(0xFF92400E),        // >= 6.8:1 on surface
            border = Color(0xFFFCD34D),
        ),
        danger = UkStatusTone(
            main = Color(0xFFDC2626),
            action = Color(0xFFDC2626),      // Crisp Crimson (>= 4.8:1 vs white)
            on = Color(0xFFFFFFFF),
            surface = Color(0xFFFEF2F2),
            text = Color(0xFF991B1B),        // >= 7.6:1 on surface
            border = Color(0xFFFECACA),
        ),
        info = UkStatusTone(
            main = Color(0xFF2563EB),
            action = Color(0xFF2563EB),
            on = Color(0xFFFFFFFF),
            surface = Color(0xFFEFF6FF),
            text = Color(0xFF1E40AF),        // >= 7.9:1 on surface
            border = Color(0xFFBFDBFE),
        ),
        neutral = UkStatusTone(
            main = Color(0xFF5B6472),
            action = Color(0xFF374151),
            on = Color(0xFFFFFFFF),
            surface = Color(0xFFEFECE6),
            text = Color(0xFF374151),        // >= 9.3:1 on surface
            border = Color(0xFFD6D1C7),
        ),
    ),
    sidebar = UkSidebarTokens(
        background = Color(0xFF14171C),
        surface = Color(0xFF1E232B),
        border = Color(0xFF2A313D),
        activeBg = Color(0xFF2563EB),
        activeText = Color(0xFFFFFFFF),
        text = Color(0xFFF8FAFC),
        muted = Color(0xFF94A3B8),
    ),
)

public val UkkeraDarkTokens: UkkeraTokens = UkkeraTokens(
    brand = UkBrandTokens(
        primary = Color(0xFF3B82F6),         // Bright Cobalt on dark surfaces
        primaryDark = Color(0xFF60A5FA),     // High-contrast Cobalt accent for dark headings
        primaryDeep = Color(0xFF93C5FD),
        secondary = Color(0xFF10B981),       // Bright Checkout Emerald on dark
        action = Color(0xFF2563EB),
        actionOn = Color(0xFFFFFFFF),
        container = Color(0xFF1E3A8A),
        containerBorder = Color(0xFF3B82F6),
        onContainer = Color(0xFFDBEAFE),
        ink = Color(0xFFF8FAFC),
    ),
    surface = UkSurfaceTokens(
        page = Color(0xFF0E1116),            // Deep Obsidian canvas
        card = Color(0xFF14171C),            // Elevated Obsidian card
        raised = Color(0xFF1F242D),          // Raised modal/sheet surface
        sunken = Color(0xFF1A1F27),          // Recessed dark well
        hover = Color(0xFF252B36),
        input = Color(0xFF11151B),
        scrim = Color(0x9905070A),
        disabled = Color(0xFF1F242D),
    ),
    text = UkTextTokens(
        primary = Color(0xFFF8FAFC),
        secondary = Color(0xFFCBD5E1),
        muted = Color(0xFF94A3B8),
        disabled = Color(0xFF64748B),
        onBrand = Color(0xFFFFFFFF),
        link = Color(0xFF60A5FA),
        inverse = Color(0xFF111827),
    ),
    border = UkBorderTokens(
        subtle = Color(0xFF1F242D),
        default = Color(0xFF2A313D),
        strong = Color(0xFF3B4556),
        focus = Color(0xFF60A5FA),
        input = Color(0xFF64748B),
    ),
    status = UkStatusTokens(
        success = UkStatusTone(
            main = Color(0xFF10B981),
            action = Color(0xFF059669),
            on = Color(0xFFFFFFFF),
            surface = Color(0xFF064E3B),
            text = Color(0xFFA7F3D0),
            border = Color(0xFF10B981),
        ),
        warning = UkStatusTone(
            main = Color(0xFFF59E0B),
            action = Color(0xFFD97706),
            on = Color(0xFF0F172A),
            surface = Color(0xFF451A03),
            text = Color(0xFFFDE68A),
            border = Color(0xFFB45309),
        ),
        danger = UkStatusTone(
            main = Color(0xFFEF4444),
            action = Color(0xFFDC2626),
            on = Color(0xFFFFFFFF),
            surface = Color(0xFF450A0A),
            text = Color(0xFFFECACA),
            border = Color(0xFFB91C1C),
        ),
        info = UkStatusTone(
            main = Color(0xFF60A5FA),
            action = Color(0xFF2563EB),
            on = Color(0xFFFFFFFF),
            surface = Color(0xFF1E3A8A),
            text = Color(0xFFDBEAFE),
            border = Color(0xFF3B82F6),
        ),
        neutral = UkStatusTone(
            main = Color(0xFF94A3B8),
            action = Color(0xFF475569),
            on = Color(0xFFFFFFFF),
            surface = Color(0xFF1F242D),
            text = Color(0xFFCBD5E1),
            border = Color(0xFF3B4556),
        ),
    ),
    sidebar = UkSidebarTokens(
        background = Color(0xFF0B0D11),
        surface = Color(0xFF14171C),
        border = Color(0xFF232934),
        activeBg = Color(0xFF2563EB),
        activeText = Color(0xFFFFFFFF),
        text = Color(0xFFF8FAFC),
        muted = Color(0xFF94A3B8),
    ),
)

public val LocalUkkeraTokens = staticCompositionLocalOf { UkkeraLightTokens }

// Dark Obsidian Navigation Chrome tokens
public val SidebarBg: Color @Composable get() = LocalUkkeraTokens.current.sidebar.background
public val SidebarSurface: Color @Composable get() = LocalUkkeraTokens.current.sidebar.surface
public val SidebarBorder: Color @Composable get() = LocalUkkeraTokens.current.sidebar.border
public val SidebarActiveBg: Color @Composable get() = LocalUkkeraTokens.current.sidebar.activeBg
public val SidebarText: Color @Composable get() = LocalUkkeraTokens.current.sidebar.text
public val SidebarMuted: Color @Composable get() = LocalUkkeraTokens.current.sidebar.muted

// Semantic Checkout / Success Emerald tokens
public val CheckoutEmerald: Color @Composable get() = LocalUkkeraTokens.current.status.success.main
// Dark lettering keeps small checkout labels above 4.5:1 on both emerald fills.
public val CheckoutInk: Color = Color(0xFF061710)
public val CheckoutEmeraldDark: Color @Composable get() = LocalUkkeraTokens.current.status.success.action
public val CheckoutEmeraldSoft: Color @Composable get() = LocalUkkeraTokens.current.status.success.surface
public val CheckoutEmeraldBorder: Color @Composable get() = LocalUkkeraTokens.current.status.success.border
public val CheckoutEmeraldText: Color @Composable get() = LocalUkkeraTokens.current.status.success.text

// Primary Royal Cobalt & Surface aliases (preserving every existing public token name cleanly)
public val Primary: Color @Composable get() = LocalUkkeraTokens.current.brand.primary
public val PrimaryDark: Color @Composable get() = LocalUkkeraTokens.current.brand.primaryDark
public val MintBorder: Color @Composable get() = LocalUkkeraTokens.current.brand.containerBorder
public val BrandTeal: Color @Composable get() = LocalUkkeraTokens.current.brand.primary
public val CanvasBg: Color @Composable get() = LocalUkkeraTokens.current.surface.page
public val Paper: Color @Composable get() = LocalUkkeraTokens.current.surface.page
public val SurfaceWhite: Color @Composable get() = LocalUkkeraTokens.current.surface.card
public val SurfaceSubtle: Color @Composable get() = LocalUkkeraTokens.current.surface.sunken
public val Forest: Color @Composable get() = LocalUkkeraTokens.current.brand.primaryDark
public val PrimaryEmerald: Color @Composable get() = LocalUkkeraTokens.current.brand.action
public val Mint: Color @Composable get() = LocalUkkeraTokens.current.brand.container
public val OnMint: Color @Composable get() = LocalUkkeraTokens.current.brand.onContainer
public val BrandContainerBorder: Color @Composable get() = LocalUkkeraTokens.current.brand.containerBorder
public val TextPrimary: Color @Composable get() = LocalUkkeraTokens.current.text.primary
public val Muted: Color @Composable get() = LocalUkkeraTokens.current.text.secondary
public val TextMuted: Color @Composable get() = LocalUkkeraTokens.current.text.muted
public val Outline: Color @Composable get() = LocalUkkeraTokens.current.border.default
public val InputOutline: Color @Composable get() = LocalUkkeraTokens.current.border.input
public val DisabledSurface: Color @Composable get() = LocalUkkeraTokens.current.surface.disabled
public val DisabledText: Color @Composable get() = LocalUkkeraTokens.current.text.disabled
public val SuccessSurface: Color @Composable get() = LocalUkkeraTokens.current.status.success.surface
public val SuccessBorder: Color @Composable get() = LocalUkkeraTokens.current.status.success.border
public val AmberSurface: Color @Composable get() = LocalUkkeraTokens.current.status.warning.surface
public val AmberText: Color @Composable get() = LocalUkkeraTokens.current.status.warning.text
public val AmberBorder: Color @Composable get() = LocalUkkeraTokens.current.status.warning.border
public val ErrorSurface: Color @Composable get() = LocalUkkeraTokens.current.status.danger.surface
public val ErrorText: Color @Composable get() = LocalUkkeraTokens.current.status.danger.text
public val ErrorBorder: Color @Composable get() = LocalUkkeraTokens.current.status.danger.border
public val InfoSurface: Color @Composable get() = LocalUkkeraTokens.current.status.info.surface
public val InfoText: Color @Composable get() = LocalUkkeraTokens.current.status.info.text
public val InfoBorder: Color @Composable get() = LocalUkkeraTokens.current.status.info.border
