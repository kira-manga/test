package com.ukkera.pos.app.ui

import androidx.compose.ui.graphics.Color
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyTarget
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UkkeraDesignSystemTest {

    private fun linearizeChannel(channel: Float): Double {
        val c = channel.toDouble()
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun relativeLuminance(color: Color): Double =
        0.2126 * linearizeChannel(color.red) +
            0.7152 * linearizeChannel(color.green) +
            0.0722 * linearizeChannel(color.blue)

    private fun contrastRatio(foreground: Color, background: Color): Double {
        val l1 = relativeLuminance(foreground)
        val l2 = relativeLuminance(background)
        val lighter = maxOf(l1, l2)
        val darker = minOf(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    @Test
    fun uxmGovernedActionAndTextPairsSatisfyWcagAa() {
        val t = UkkeraLightTokens
        // UXM-2.1 governed brand.action / brand.actionOn & fill-vs-card boundary
        assertTrue(contrastRatio(t.brand.actionOn, t.brand.action) >= 4.5)
        assertTrue(contrastRatio(t.brand.action, t.surface.card) >= 3.0)
        assertTrue(contrastRatio(t.brand.action, t.surface.page) >= 3.0)
        // UXM-2.1 governed danger.action / on & fill-vs-card boundary
        assertTrue(contrastRatio(t.status.danger.on, t.status.danger.action) >= 4.5)
        assertTrue(contrastRatio(t.status.danger.action, t.surface.card) >= 3.0)
        // Active container ink
        assertTrue(contrastRatio(t.brand.onContainer, t.brand.container) >= 4.5)
        // Primary, secondary, muted, and link text on card & page
        assertTrue(contrastRatio(t.text.primary, t.surface.card) >= 4.5)
        assertTrue(contrastRatio(t.text.primary, t.surface.page) >= 4.5)
        assertTrue(contrastRatio(t.text.secondary, t.surface.card) >= 4.5)
        assertTrue(contrastRatio(t.text.secondary, t.surface.page) >= 4.5)
        assertTrue(contrastRatio(t.text.muted, t.surface.card) >= 4.5)
        assertTrue(contrastRatio(t.text.muted, t.surface.page) >= 4.5)
        assertTrue(contrastRatio(t.text.link, t.surface.card) >= 4.5)
        // Status tones
        assertTrue(contrastRatio(t.status.success.text, t.status.success.surface) >= 4.5)
        assertTrue(contrastRatio(t.status.warning.text, t.status.warning.surface) >= 4.5)
        assertTrue(contrastRatio(t.status.danger.text, t.status.danger.surface) >= 4.5)
        assertTrue(contrastRatio(t.status.info.text, t.status.info.surface) >= 4.5)
        assertTrue(contrastRatio(t.status.neutral.text, t.status.neutral.surface) >= 4.5)
        // Two-tone focus ring & input outline UI boundary (>= 3:1 vs every adjacent surface)
        val selectedSidebarSurface = Color(0xFFD0E6E6)
        val highlightedActionSurface = Color(0xFF326674)
        assertTrue(contrastRatio(t.border.focus, t.surface.card) >= 3.0)
        assertTrue(contrastRatio(t.border.focus, t.surface.page) >= 3.0)
        assertTrue(contrastRatio(t.border.focus, t.brand.container) >= 3.0)
        assertTrue(contrastRatio(t.border.focus, selectedSidebarSurface) >= 3.0)
        // Inner white separation halo clears >= 3:1 against dark CTAs and outer focus ring
        assertTrue(contrastRatio(t.surface.card, t.brand.action) >= 3.0)
        assertTrue(contrastRatio(t.surface.card, highlightedActionSurface) >= 3.0)
        assertTrue(contrastRatio(t.surface.card, t.status.danger.action) >= 3.0)
        assertTrue(contrastRatio(t.border.input, t.surface.card) >= 3.0)
    }

    @Test
    fun employeePolicyTargetSupportsHumanReadableLoginWithoutBreakingLegacyCallers() {
        val scope = BranchScope(
            organizationId = DomainId("11111111-1111-4111-8111-111111111111"),
            companyId = DomainId("22222222-2222-4222-8222-222222222222"),
            branchId = DomainId("33333333-3333-4333-8333-333333333333"),
        )
        val actorId = DomainId("44444444-4444-4444-8444-444444444444")
        val rev = Revision(2L)
        val legacy = LocalSetupEmployeePolicyTarget(scope = scope, actorId = actorId, expectedPolicyRevision = rev)
        assertNull(legacy.login)
        assertEquals(actorId, legacy.actorId)

        val withLogin = LocalSetupEmployeePolicyTarget(
            scope = scope,
            actorId = actorId,
            expectedPolicyRevision = rev,
            login = "sara.cashier",
        )
        assertEquals("sara.cashier", withLogin.login)
        assertEquals("LocalSetupEmployeePolicyTarget([REDACTED])", withLogin.toString())
    }
}
