package com.ukkera.pos.app

import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppNavigator
import com.ukkera.pos.app.navigation.LeaveGuard
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.NavigationResult
import com.ukkera.pos.app.navigation.SecurityRoot
import com.ukkera.pos.app.training.TrainingWorkspace
import com.ukkera.pos.app.ui.AccessibleAnnouncementKind
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.BilingualAccessibilitySemantics
import com.ukkera.pos.app.ui.BilingualRtlFormatting
import com.ukkera.pos.security.InteractiveSessionFence
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.Quantity
import kotlinx.coroutines.test.runTest
import kotlin.test.*

/**
 * Shared verification for #40 (#199 / #200):
 * - #199: Private navigation restoration quarantine/re-authorization/leave-guard preservation and
 *   session-scoped media cache eviction & zeroing across actor switch, LRU pressure, and logout.
 * - #200: Arabic RTL Unicode LRI/PDI bidirectional isolation for mixed-number/currency/code strings,
 *   exact decimal formatting without floating-point drift, touch-target bounds, and bilingual
 *   assertive/polite accessibility announcements.
 */
class ScopedMediaNavigationAndRtlAccessibilityTest {
    private fun id() = DomainId.random()

    @Test
    fun scopedMediaCacheEnforcesSessionFenceActorIsolationLruAndZeroingOnLogout() {
        val fence = InteractiveSessionFence()
        val cache = ScopedSessionMediaCache(fence = fence, maxEntries = 2, maxBytes = 64, maxEntryBytes = 32)
        val companyId = id()
        val branchA = id()
        val branchB = id()
        val cashier1 = id()
        val cashier2 = id()
        val scope1 = ScopedMediaScope(companyId, branchA, cashier1)
        val scope2 = ScopedMediaScope(companyId, branchA, cashier2)
        val scopeBranchB = ScopedMediaScope(companyId, branchB, cashier1)

        val ticket1 = cache.bind(scope1)
        val img1 = ByteArray(24) { (it + 1).toByte() }
        val img2 = ByteArray(24) { (it + 33).toByte() }
        val img3 = ByteArray(24) { (it + 65).toByte() }

        assertTrue(cache.put(ticket1, scope1, "sku/1/thumb", "image/png", img1))
        assertFalse(cache.put(ticket1, scope1, "sku/bad", "text/html", img1), "Disallowed MIME type must be refused")
        assertFalse(cache.put(ticket1, scope2, "sku/cross", "image/png", img1), "Cross-actor write must be refused")
        assertNull(cache.get(ticket1, scope2, "sku/1/thumb"), "Cross-actor read must be refused")
        assertNull(cache.get(ticket1, scopeBranchB, "sku/1/thumb"), "Cross-branch read must be refused")

        // Verify defensive copy returned and LRU eviction wipes eldest entry when exceeding maxEntries=2
        assertContentEquals(img1, cache.get(ticket1, scope1, "sku/1/thumb"))
        assertTrue(cache.put(ticket1, scope1, "sku/2/thumb", "image/jpeg", img2))
        assertEquals(2, cache.entryCount)
        assertEquals(48, cache.usedBytes)
        assertTrue(cache.put(ticket1, scope1, "sku/3/thumb", "image/webp", img3))
        assertEquals(2, cache.entryCount)
        assertNull(cache.get(ticket1, scope1, "sku/1/thumb"), "Eldest entry must be LRU-evicted")
        assertTrue(cache.wipedBytesTotal >= 24L)

        // Switching to cashier2 immediately invalidates ticket1 and wipes all cached buffers
        val ticket2 = cache.bind(scope2)
        assertEquals(0, cache.entryCount)
        assertEquals(0, cache.usedBytes)
        assertNull(cache.get(ticket1, scope1, "sku/2/thumb"), "Old ticket must fail after actor switch")
        assertTrue(cache.put(ticket2, scope2, "sku/c2", "image/png", img1))
        assertEquals(1, cache.entryCount)

        // Session logout cleanup wipes every byte and leaves zero retained entries
        val cleanup = LocalSessionCleanup()
        cache.evictAllOnSessionEnd(cleanup)
        assertFalse(cleanup.failed)
        assertEquals(0, cache.entryCount)
        assertEquals(0, cache.usedBytes)
        assertNull(cache.get(ticket2, scope2, "sku/c2"), "Ticket must be rejected after session end")
    }

    @Test
    fun privateNavigationRestorationProtectsFramesAndEnforcesLiveAuthorizationAndLeaveGuards() = runTest {
        val fence = InteractiveSessionFence()
        val cache = ScopedSessionMediaCache(fence)
        val navigator = AppNavigator()
        val coordinator = PrivateNavigationSessionCoordinator(navigator, cache)
        val branchDisplay = TrainingWorkspace.display(company = false)
        val scope = ScopedMediaScope(id(), id(), id())

        // Unauthenticated bootstrap: zero protected frames allowed, no checkpoint emitted
        assertFalse(coordinator.isProtectedFrameAllowed)
        assertNull(coordinator.capturePrivateCheckpoint())

        // Enter branch workspace, switch to ORDERS area, capture private checkpoint
        navigator.replaceRoot(SecurityRoot.BRANCH_WORKSPACE, branchDisplay)
        assertTrue(coordinator.isProtectedFrameAllowed)
        assertEquals(NavigationResult.CHANGED, navigator.navigate(NavigationAction.SelectArea(AppArea.ORDERS), navigator.token()))
        val checkpoint = assertNotNull(coordinator.capturePrivateCheckpoint())
        assertFalse(checkpoint.contains("password", ignoreCase = true))

        // Dirty leave guard blocks checkpoint capture
        val guardHandle = assertNotNull(navigator.registerGuard(navigator.state.value.activeEntry.id, LeaveGuard.DIRTY))
        assertNull(coordinator.capturePrivateCheckpoint(), "Dirty leave guard must not capture a clean checkpoint")
        navigator.removeGuard(guardHandle)

        // Leave workspace -> end session -> quarantine checkpoint before authentication
        val cleanup = LocalSessionCleanup()
        coordinator.endSession(cleanup)
        navigator.replaceRoot(SecurityRoot.BOOTSTRAP)
        assertFalse(coordinator.isProtectedFrameAllowed)
        assertTrue(coordinator.quarantineBeforeAuthentication(checkpoint))
        assertFalse(coordinator.isProtectedFrameAllowed, "Quarantining checkpoint must NOT render protected frames")

        // Authenticate and deny route via live authorization -> restore refused safely
        navigator.replaceRoot(SecurityRoot.BRANCH_WORKSPACE, branchDisplay)
        val (_, deniedRestore) = coordinator.restoreAfterAuthentication(scope) { false }
        assertFalse(deniedRestore, "Denied live route authorization must refuse restoration")

        // Quarantine again, authenticate, and approve live authorization -> restores exact selected area
        navigator.replaceRoot(SecurityRoot.BOOTSTRAP)
        assertTrue(coordinator.quarantineBeforeAuthentication(checkpoint))
        navigator.replaceRoot(SecurityRoot.BRANCH_WORKSPACE, branchDisplay)
        val (ticket, approvedRestore) = coordinator.restoreAfterAuthentication(scope) { true }
        assertTrue(approvedRestore)
        assertEquals(AppArea.ORDERS, navigator.state.value.selectedArea)
        assertTrue(cache.put(ticket, scope, "catalog/item-1", "image/png", byteArrayOf(1, 2, 3, 4)))
        assertEquals(1, cache.entryCount)
    }

    @Test
    fun arabicRtlIsolatesMixedNumbersBarcodesAndExposesBilingualAccessibilitySemantics() {
        val unitKg = id()
        val name = LocalText("Aged Cheese", "جبن معتق")
        val unitLabel = LocalText("kg", "كجم")
        val qty = Quantity(unitKg, 1_250, 3) // exact 1.250 kg
        val total = Money(Currency.EGP, 28_750) // 287.50 EGP

        val arLine = BilingualRtlFormatting.formatLineItemSummary(
            AppLanguage.ARABIC, name, "0062210004567", qty, unitLabel, total,
        )
        assertTrue(BilingualRtlFormatting.hasBalancedIsolates(arLine), "Arabic RTL line must have balanced LRI/PDI isolates")
        assertTrue(arLine.contains("\u20660062210004567\u2069"), "Leading-zero barcode must stay LTR-isolated")
        assertTrue(arLine.contains("جبن معتق"))
        assertTrue(arLine.contains("ج.م"))
        assertTrue(arLine.contains("١٫٢٥٠"), "Exact Arabic decimal quantity without float drift")

        val enDelta = BilingualRtlFormatting.formatSignedMoney(AppLanguage.ENGLISH, Money(Currency.EGP, -1_250))
        val arDelta = BilingualRtlFormatting.formatSignedMoney(AppLanguage.ARABIC, Money(Currency.EGP, -1_250))
        assertEquals("\u2066-12.50\u2069 EGP", enDelta)
        assertEquals("\u2066-١٢٫٥٠\u2069 ج.م", arDelta)
        assertTrue(BilingualRtlFormatting.hasBalancedIsolates(arDelta))

        // Accessibility touch target and live-region announcement parity
        assertFalse(BilingualAccessibilitySemantics.meetsMinimumTouchTarget(44, 48))
        assertTrue(BilingualAccessibilitySemantics.meetsMinimumTouchTarget(48, 48))

        val arLock = BilingualAccessibilitySemantics.announcement(AccessibleAnnouncementKind.SESSION_LOCKED, AppLanguage.ARABIC)
        val enLock = BilingualAccessibilitySemantics.announcement(AccessibleAnnouncementKind.SESSION_LOCKED, AppLanguage.ENGLISH)
        assertTrue(arLock.assertive && enLock.assertive)
        assertTrue(arLock.message.contains("تم قفل الجلسة"))
        assertTrue(enLock.message.contains("Session locked"))

        val arUncertain = BilingualAccessibilitySemantics.announcement(
            AccessibleAnnouncementKind.OUTPUT_JOB_UNCERTAIN, AppLanguage.ARABIC, detailCode = "JOB-401",
        )
        assertTrue(arUncertain.assertive)
        assertTrue(arUncertain.message.contains("\u2066JOB-401\u2069"))
        assertTrue(BilingualRtlFormatting.hasBalancedIsolates(arUncertain.message))

        val arTotal = BilingualAccessibilitySemantics.announcement(
            AccessibleAnnouncementKind.TOTALS_UPDATED, AppLanguage.ARABIC, amount = total,
        )
        assertFalse(arTotal.assertive, "Totals update should be polite live region")
        assertTrue(BilingualRtlFormatting.hasBalancedIsolates(arTotal.message))
    }
}
