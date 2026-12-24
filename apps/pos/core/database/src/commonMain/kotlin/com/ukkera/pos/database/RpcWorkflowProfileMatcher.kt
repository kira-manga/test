package com.ukkera.pos.database

/**
 * Single authoritative key-membership matcher for [LocalMasterRpcWorkflowProfile] reads and commands.
 * Eliminates duplicated 12-way profile switches across changefeed reads and RPC business authorization.
 * Membership is inert route selection only; installed handlers still validate normalized payloads
 * and current authorization requirements.
 */
internal object RpcWorkflowProfileMatcher {
    private class ProfileRule(
        val acceptsRead: (ReadKey) -> Boolean,
        val acceptsCommand: (CommandKey) -> Boolean,
    )

    private val openRule = ProfileRule(acceptsRead = { true }, acceptsCommand = { true })

    private val rules: Map<LocalMasterRpcWorkflowProfile, ProfileRule> =
        LocalMasterRpcWorkflowProfile.entries.associateWith { profile ->
            when (profile) {
                LocalMasterRpcWorkflowProfile.SUPPLIERS,
                LocalMasterRpcWorkflowProfile.WAREHOUSES,
                -> openRule
                LocalMasterRpcWorkflowProfile.REPORTS ->
                    ProfileRule({ LocalMasterReportRpcKeysV1.accepts(it) }, { LocalMasterReportRpcKeysV1.accepts(it) })
                LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS ->
                    ProfileRule({ LocalMasterStockTransferRpcKeysV1.accepts(it) }, { LocalMasterStockTransferRpcKeysV1.accepts(it) })
                LocalMasterRpcWorkflowProfile.KITCHEN ->
                    ProfileRule({ LocalMasterKitchenRpcKeysV1.accepts(it) }, { LocalMasterKitchenRpcKeysV1.accepts(it) })
                LocalMasterRpcWorkflowProfile.RETAIL_ORDERS ->
                    ProfileRule({ LocalMasterRetailOrderRpcKeysV1.accepts(it) }, { LocalMasterRetailOrderRpcKeysV1.accepts(it) })
                LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS ->
                    ProfileRule({ LocalMasterPaymentCorrectionRpcKeysV1.accepts(it) }, { LocalMasterPaymentCorrectionRpcKeysV1.accepts(it) })
                LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS ->
                    ProfileRule({ LocalMasterCustomerReceiptRpcKeysV1.accepts(it) }, { LocalMasterCustomerReceiptRpcKeysV1.accepts(it) })
                LocalMasterRpcWorkflowProfile.FOOD_CHECKS ->
                    ProfileRule({ LocalMasterFoodCheckRpcKeysV1.accepts(it) }, { LocalMasterFoodCheckRpcKeysV1.accepts(it) })
                LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL ->
                    ProfileRule({ LocalMasterFoodCashFinancialRpcKeysV1.accepts(it) }, { LocalMasterFoodCashFinancialRpcKeysV1.accepts(it) })
                LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS ->
                    ProfileRule({ LocalMasterFoodTableAssignmentRpcKeysV1.accepts(it) }, { LocalMasterFoodTableAssignmentRpcKeysV1.accepts(it) })
                LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE ->
                    ProfileRule({ LocalMasterInvoiceCaptureRpcKeysV1.accepts(it) }, { LocalMasterInvoiceCaptureRpcKeysV1.accepts(it) })
                LocalMasterRpcWorkflowProfile.INVOICE_MATCHING ->
                    ProfileRule({ LocalMasterInvoiceMatchingRpcKeysV1.accepts(it) }, { LocalMasterInvoiceMatchingRpcKeysV1.accepts(it) })
                LocalMasterRpcWorkflowProfile.LAN_BUSINESS ->
                    ProfileRule({ LocalMasterLanBusinessRpcKeysV1.accepts(it) }, { LocalMasterLanBusinessRpcKeysV1.accepts(it) })
            }
        }

    fun acceptsRead(profile: LocalMasterRpcWorkflowProfile, query: ReadKey): Boolean =
        rules.getValue(profile).acceptsRead(query)

    fun acceptsCommand(profile: LocalMasterRpcWorkflowProfile, command: CommandKey): Boolean =
        rules.getValue(profile).acceptsCommand(command)
}
