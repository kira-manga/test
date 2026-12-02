package com.ukkera.pos.app

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Supporting UI contract checks for #83 container-deposit actions, record kinds, and report section. */
class LocalDepositPresentationSupportingTest {
    @Test
    fun depositActionsAppearOnlyInReturnsAndCashWorkflows() {
        for (action in listOf(LocalAction.DEPOSIT_COLLECT, LocalAction.DEPOSIT_RETURN)) {
            assertTrue(action.canAppearIn(LocalWorkflow.RETURNS))
            assertTrue(action.canAppearIn(LocalWorkflow.CASH))
            assertFalse(action.canAppearIn(LocalWorkflow.CHECKOUT))
            assertFalse(action.canAppearIn(LocalWorkflow.REPORTS))
            assertFalse(action.canAppearIn(LocalWorkflow.KITCHEN))
        }
    }

    @Test
    fun containerDepositsReportSectionIsDistinctFromPaidSales() {
        assertTrue(LocalBranchReportSection.CONTAINER_DEPOSITS in LocalBranchReportSection.entries)
        assertTrue(LocalBranchReportSection.PAID_SALES != LocalBranchReportSection.CONTAINER_DEPOSITS)
        val query = LocalBranchReportQuery(LocalBranchReportSection.CONTAINER_DEPOSITS)
        assertTrue(query.selectedSaleId == null && query.after == null)
    }
}
