package com.ukkera.pos.app.gateway.supporting

import com.ukkera.pos.app.LocalAction
import com.ukkera.pos.app.gateway.LocalWorkflowInstallation
import com.ukkera.pos.app.gateway.requireLanBusinessMutation
import com.ukkera.pos.catalog.store.LocalCountSurplusApprovalProfile
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.inventory.StockCustody
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.types.*
import kotlin.test.*

/** Self-authored, NOT independent. Checks the installed client route without supplying authority. */
class LanStockCountRoutingSupportingTest {
    @Test fun normalizedCountsUseOnlyTheirExactLanActions() {
        val installation = LocalWorkflowInstallation.remoteBusiness()
        val transfers = LocalWorkflowInstallation.directoryOnly(LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS)
        val position = LocalStockPositionRef(DomainId.random(), DomainId.random(), null, StockCustody.RELEASED)
        val countId = DomainId.random()
        val capture = LocalCountCaptureRequest(countId, position, Revision(1), "synthetic.count.capture")
        val post = LocalCountPostRequest(countId, Revision(1), Quantity(DomainId.random(), 3, 0), "synthetic.count.post")
        val operation = OperationId.random()
        assertTrue(installation.has(LocalStockStoreProfile.COUNT))
        assertTrue(installation.has(LocalCountSurplusApprovalProfile.QUERY))
        assertFalse(installation.has(LocalCountSurplusApprovalProfile.COMMAND))
        assertFalse(transfers.has(LocalStockStoreProfile.COUNT))
        for ((action, request) in listOf(
            LocalAction.COUNT_CAPTURE to LocalStockRelationalCommandsV2.captureCount(operation, capture),
            LocalAction.COUNT_POST to LocalStockRelationalCommandsV2.postCount(operation, post),
        )) {
            assertTrue(installation.allows(action))
            assertFalse(transfers.allows(action))
            requireLanBusinessMutation(action, request)
            assertFails { requireLanBusinessMutation(LocalAction.WAREHOUSE_TRANSFER, request) }
            assertFails { requireLanBusinessMutation(action, MutationRequest(OperationId.random(), request.command, request.payload)) }
            assertFails { requireLanBusinessMutation(action, MutationRequest(operation, request.command, request.payload, DomainId.random())) }
        }
        assertFails { requireLanBusinessMutation(LocalAction.COUNT_CAPTURE, LocalStockCommands.captureCount(operation, capture)) }
        assertFails { requireLanBusinessMutation(LocalAction.COUNT_POST, LocalStockCommands.postCount(operation, post)) }
    }
}
