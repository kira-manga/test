package com.ukkera.pos.sales

import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.Revision
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

class Wave19CashCancelClosingTest {
    @Test
    fun cancelClosingIsForbiddenWhileClosingDispositionSafeTransferIsActive() = runTest {
        val f = SalesFixture()
        val opened = f.openCash(egp(200))
        val clear = ClosingWorkReadSet(f.scope, f.owner, Revision(1), emptyList(), emptyList())
        val closing = CashSessions.beginClosing(
            f.command(SecurityAction.CASH_CLOSE, opened.id, opened.revision),
            opened,
            opened.revision,
            clear,
            clear.revision,
        ).value

        assertRule(SalesRule.CLOSING_TRANSFER_PENDING) {
            CashSessions.cancelClosing(
                f.command(SecurityAction.CASH_CLOSE, closing.id, closing.revision),
                closing,
                closing.revision,
                hasClosingSafeTransfer = true,
            )
        }
        assertRule(SalesRule.CLOSING_TRANSFER_PENDING) {
            CashSessions.requireHistoricalCancelClosingBefore(
                closing,
                f.owner,
                closing.revision,
                hasClosingSafeTransfer = true,
            )
        }

        // Without an active closing safe transfer, cancelClosing still reopens cleanly
        val reopened = CashSessions.cancelClosing(
            f.command(SecurityAction.CASH_CLOSE, closing.id, closing.revision),
            closing,
            closing.revision,
            hasClosingSafeTransfer = false,
        ).value
        assertEquals(CashSessionStatus.OPEN, reopened.status)
        assertEquals(egp(200), reopened.expectedCash)
    }
}
